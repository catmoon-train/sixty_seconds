package net.exmo.sixty_seconds.logic;

import net.minecraft.core.BlockPos;
import net.exmo.sixty_seconds.SixtySecondsPhase;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.Bootstrap;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.UUID;

/** 无世界、无服务器。核对实际 NBT 往返、不同维度与新旧对局的归属及刷新上限。 */
public final class EncounterCheck {
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        for (var phase : SixtySecondsPhase.values()) {
            require(!EncounterState.playing(false, phase, 1), "stopped");
            require(!EncounterState.playing(true, phase, 0), "day zero");
            require(EncounterState.playing(true, phase, 1) == (phase == SixtySecondsPhase.DAY), "phase");
        }
        var home = new BlockPos(-125, 88, 204);
        for (int range : new int[]{18, 20, 30, 48}) {
            require(EncounterState.inside(home, range, home.east(range)), "patrol edge");
            require(!EncounterState.inside(home, range, home.east(range).above()), "out of range");
        }
        var book = EncounterState.fresh();
        String key = "water/sixty_seconds:ocean";
        String habitat = "habitat/sixty_seconds:ocean/-1/0/CORAL_FIELD";
        require(OceanCreatureSpawner.habitatDue(book, habitat, 1, 0), "habitat first entry");
        book.putLong(habitat + "/attempt", 100);
        require(!OceanCreatureSpawner.habitatDue(book, habitat, 1, 299), "habitat failed retry cooldown");
        require(OceanCreatureSpawner.habitatDue(book, habitat, 1, 300), "habitat retry");
        book.putInt(habitat + "/day", 1);
        require(!OceanCreatureSpawner.habitatDue(book, habitat, 1, 10000), "habitat multiplayer daily quota");
        require(OceanCreatureSpawner.habitatDue(book, habitat, 2, 10000), "habitat next day");
        require(OceanCreatureSpawner.habitatDue(book, habitat + "/other", 1, 10000), "habitat isolation");
        require(OceanCreatureSpawner.usedToday(book, key, 1, 0) == 0, "first roll");
        book.putLong(key + "/last", 100);
        book.putInt(key + "/day", 4);
        book.putInt(key, 2);
        require(OceanCreatureSpawner.usedToday(book, key, 4, 6099) < 0, "duplicate scheduler");
        require(OceanCreatureSpawner.usedToday(book, key, 4, 6100) == 2, "interval");
        book.putInt(key, 3);
        String slot = "garrison/sixty_seconds:ocean/-1/2/3";
        var id = UUID.randomUUID();
        book.putUUID(slot, id);
        var tag = new CompoundTag();
        tag.putUUID(EncounterState.ROUND, book.getUUID(EncounterState.ROUND));
        tag.putString(EncounterState.SLOT, slot);
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(book, new DataOutputStream(bytes));
        var saved = NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        require(EncounterState.current(tag, id, saved), "resume");
        require(!EncounterState.current(tag, id, EncounterState.fresh()), "new game");
        tag.putInt(EncounterState.DAY, 4);
        var enabled = new EncounterState.Rules(0, true, true, 7, null);
        require(OceanPopulation.eligible(enabled, tag, id, saved, 4), "active creature");
        require(!OceanPopulation.eligible(enabled, tag, id, saved, 5), "stale creature");
        require(!OceanPopulation.eligible(enabled, tag, id, EncounterState.fresh(), 4), "stale round");
        for (var disabled : new EncounterState.Rules[]{new EncounterState.Rules(0, true, false, 7, null),
                new EncounterState.Rules(0, false, true, 7, null)}) {
            require(!OceanPopulation.eligible(disabled, tag, id, saved, 4), "disabled");
        }
        saved.putUUID(slot, UUID.randomUUID());
        require(!EncounterState.current(tag, id, saved), "replaced boss");
        require(OceanCreatureSpawner.usedToday(saved, key, 4, 6100) < 0, "daily cap");
        require(OceanCreatureSpawner.usedToday(saved, key, 5, 6100) == 0, "next day");
        require(OceanCreatureSpawner.usedToday(saved, "water/minecraft:overworld", 4, 6100) == 0, "dimension");
        for (int day = 0; day <= 18; day++) {
            require(OceanCreatureSpawner.leviathanDue(day, -1) == (day == 6 || day == 12 || day == 18), "period");
            require(!OceanCreatureSpawner.leviathanDue(day, day), "repeat leviathan");
        }
        System.out.println("Encounter phases, switches, patrol, NBT, ownership, dimensions, cap and event period passed");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
