package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.bridge.stubs.SixtySecGameRoundEndComponent;
import net.exmo.sixty_seconds.bridge.GameUtils;
import net.exmo.sixty_seconds.SixtySecondsPhase;
import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.network.SixtySecondsEndGamePayload;
import net.exmo.sixty_seconds.state.SixtySecondsState;
import net.exmo.sixty_seconds.bridge.fabric.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.stream.Collectors;

/**
 * 胜负判定：
 * <ul>
 *   <li>存活「幸存者」= 存活(非旁观) 且 <b>非怪物</b> 的玩家（倒地仍算在场，可被救）。</li>
 *   <li>游戏进行中若<b>无任何存活幸存者</b>（全死/全变怪）→ 提前结束，幸存者失败。</li>
 *   <li>活过第 7 天且仍有存活幸存者 → 幸存者胜。</li>
 *   <li>抵达幸存者阵营（{@link #reachSurvivorCamp}）→ 立即幸存者胜（触发点为后续设计）。</li>
 * </ul>
 */
public final class SixtySecondsWinConditions {
    private SixtySecondsWinConditions() {
    }

    /** 游戏日每 tick 调用：无存活幸存者则提前结束。 */
    public static void tick(ServerLevel level, SixtySecondsState.Data data) {
        if (data.phase != SixtySecondsPhase.DAY) {
            return;
        }
        // Disconnecting from a single-player world is not a game-over
        // condition.  Wait for the player to return so the save manager can
        // resume the unfinished round.
        if (level.players().isEmpty()) {
            return;
        }
        if (level.getGameTime() % 20 != 0) {
            return;
        }
        if (!anySurvivorAlive(level)) {
            endGame(level, data, !data.helicopterEvacuated.isEmpty());
        }
    }

    /** 第 7 天结束调用：有存活幸存者则胜，否则败。 */
    public static void finish(ServerLevel level, SixtySecondsState.Data data) {
        endGame(level, data, survivorsSucceeded(anySurvivorAlive(level),!data.helicopterEvacuated.isEmpty()));
    }

    static boolean survivorsSucceeded(boolean alive,boolean evacuated) {return alive || evacuated;}

    /** 抵达幸存者阵营：立即判幸存者胜（供未来触发点调用）。 */
    public static boolean reachSurvivorCamp(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        SixtySecondsState.Data data = SixtySecondsState.get(level);
        if (data.phase != SixtySecondsPhase.DAY) {
            return false;
        }
        broadcast(level, Component.translatable("message.sixty_seconds.sixty_seconds.reach_survivors",
                player.getGameProfile().getName()).withStyle(ChatFormatting.GOLD));
        endGame(level, data, true);
        return true;
    }

    /** 隐藏通关 · 救援抵达（救援信标倒计时结束，见 {@link SixtySecondsRescue}）：立即判幸存者胜。 */
    public static void rescueArrived(ServerLevel level, SixtySecondsState.Data data) {
        if (data.phase != SixtySecondsPhase.DAY) {
            return;
        }
        broadcast(level, Component.translatable("message.sixty_seconds.sixty_seconds.rescue_arrived")
                .withStyle(ChatFormatting.GOLD));
        endGame(level, data, true);
    }

    /**
     * 是否还有「存活幸存者」。<b>等待自动复活的玩家也算</b>——否则开着自动复活时，一波团灭会在
     * 谁都还没复活的那几分钟里直接判负，复活功能形同虚设（{@code SixtySecondsAutoRevive.anyPendingRevive}
     * 在开关关闭时恒为 false，旧行为不变）。
     */
    private static boolean anySurvivorAlive(ServerLevel level) {
        for (ServerPlayer player : level.players()) {
            if (GameUtils.isPlayerEliminated(player)) {
                continue;
            }
            // 游戏进行中，创造模式玩家视作正在参与游戏的玩家（如单人测试时切创造不应结束游戏）
            if (player.isCreative()) {
                return true;
            }
            if (!GameUtils.isPlayerAliveAndSurvival(player)) {
                continue;
            }
            if (!SixtySecondsStatsComponent.KEY.get(player).monster) {
                return true;
            }
        }
        return SixtySecondsAutoRevive.anyPendingRevive(level);
    }

    private static void endGame(ServerLevel level, SixtySecondsState.Data data, boolean survivorsWin) {
        if (data.phase == SixtySecondsPhase.FINISHED) {
            return;
        }
        data.phase = SixtySecondsPhase.FINISHED;
        SixtySecGameRoundEndComponent roundEnd = SixtySecGameRoundEndComponent.KEY.get(level);
        GameUtils.WinStatus status = survivorsWin ? GameUtils.WinStatus.PASSENGERS : GameUtils.WinStatus.KILLERS;
        roundEnd.setRoundEndData(level.players(), status);

        // 构建并发送 60s 专属结算数据
        var builder = SixtySecondsEndGamePayload.builder()
                .winStatus(status)
                .dayNumber(data.dayNumber).totalDays(SixtySecondsManager.totalDays(level));
        for (ServerPlayer player : level.players()) {
            var stats = SixtySecondsStatsComponent.KEY.get(player);
            boolean evac = data.helicopterEvacuated.contains(player.getUUID());
            // 直升机撤离者恒为赢家；其余幸存者按存活状态判胜
            boolean hasWon = evac || (survivorsWin && !stats.monster
                    && !GameUtils.isPlayerEliminated(player));
            // 倒地/死亡信息：撤离玩家不算死亡（尽管切了旁观）
            boolean wasDead = evac ? false
                    : !GameUtils.isPlayerAliveAndSurvival(player);
            builder.addPlayer(new SixtySecondsEndGamePayload.PlayerResult(
                    player.getUUID(),
                    player.getGameProfile().getName(),
                    wasDead,
                    stats.monster,
                    evac,
                    stats.teamId,
                    hasWon));
        }
        for(var result:SixtySecondsSaveManager.offlineResults(level,survivorsWin)) builder.addPlayer(result);
        var payload = builder.build();
        for (ServerPlayer player : level.players()) {
            ServerPlayNetworking.send(player, payload);
        }

        // 把结算内容同步发一份到聊天栏（与结算界面内容一致）
        boolean win = status == GameUtils.WinStatus.PASSENGERS;
        broadcast(level, Component.translatable(win
                        ? "screen.sixty_seconds.sixty_seconds.end_win"
                        : "screen.sixty_seconds.sixty_seconds.end_lose")
                .withStyle(win ? ChatFormatting.GOLD : ChatFormatting.RED));
        broadcast(level, Component.translatable("screen.sixty_seconds.sixty_seconds.end_day", payload.dayNumber(), SixtySecondsManager.totalDays(level))
                .withStyle(ChatFormatting.YELLOW));
        broadcast(level, Component.literal("==========").withStyle(ChatFormatting.GRAY));
        int survived = 0, dead = 0, monster = 0, evac = 0;
        for (var pr : payload.players()) {
            if (pr.helicopterEvacuated()) evac++;
            else if (pr.isMonster()) monster++;
            else if (pr.wasDead()) dead++;
            else survived++;
        }
        broadcast(level, Component.translatable("screen.sixty_seconds.sixty_seconds.end_survived")
                .append(": ").append(Component.literal(String.valueOf(survived)).withStyle(ChatFormatting.GREEN))
                .append("   ").append(Component.translatable("screen.sixty_seconds.sixty_seconds.end_dead"))
                .append(": ").append(Component.literal(String.valueOf(dead)).withStyle(ChatFormatting.RED))
                .append("   ").append(Component.translatable("screen.sixty_seconds.sixty_seconds.end_monster"))
                .append(": ").append(Component.literal(String.valueOf(monster)).withStyle(ChatFormatting.DARK_PURPLE))
                .withStyle(ChatFormatting.WHITE));
        broadcast(level, Component.translatable("screen.sixty_seconds.sixty_seconds.end_evacuated", evac, payload.players().size())
                .withStyle(ChatFormatting.AQUA));
        broadcast(level, Component.literal("==========").withStyle(ChatFormatting.GRAY));
        payload.players().stream()
                .collect(Collectors.groupingBy(SixtySecondsEndGamePayload.PlayerResult::teamId))
                .entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> {
                    broadcast(level, Component.translatable("screen.sixty_seconds.sixty_seconds.end_team", entry.getKey())
                            .withStyle(ChatFormatting.BLUE));
                    for (var pr : entry.getValue()) {
                        String tagKey;
                        ChatFormatting tagColor;
                        if (pr.helicopterEvacuated()) {
                            tagKey = "screen.sixty_seconds.sixty_seconds.end_tag_evacuated";
                            tagColor = ChatFormatting.AQUA;
                        } else if (pr.isMonster()) {
                            tagKey = "screen.sixty_seconds.sixty_seconds.end_tag_monster";
                            tagColor = ChatFormatting.DARK_PURPLE;
                        } else if (pr.wasDead()) {
                            tagKey = "screen.sixty_seconds.sixty_seconds.end_tag_dead";
                            tagColor = ChatFormatting.RED;
                        } else {
                            tagKey = "screen.sixty_seconds.sixty_seconds.end_tag_survived";
                            tagColor = ChatFormatting.GREEN;
                        }
                        broadcast(level, Component.literal("  • ").append(Component.literal(pr.name()))
                                .append(" ").append(Component.translatable(tagKey).withStyle(tagColor)));
                    }
                });

        // A completed round is not resumable.
        GameUtils.stopGame(level, false);
    }

    private static void broadcast(ServerLevel level, Component message) {
        for (ServerPlayer player : level.players()) {
            player.displayClientMessage(message, false);
        }
    }
}
