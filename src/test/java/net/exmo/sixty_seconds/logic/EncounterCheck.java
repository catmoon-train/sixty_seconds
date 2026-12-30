package net.exmo.sixty_seconds.logic;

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
        var book = EncounterState.fresh();
        String key = "water/sixty_seconds:ocean";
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
        saved.putUUID(slot, UUID.randomUUID());
        require(!EncounterState.current(tag, id, saved), "replaced boss");
        require(OceanCreatureSpawner.usedToday(saved, key, 4, 6100) < 0, "daily cap");
        require(OceanCreatureSpawner.usedToday(saved, key, 5, 6100) == 0, "next day");
        require(OceanCreatureSpawner.usedToday(saved, "water/minecraft:overworld", 4, 6100) == 0, "dimension");
        for (int day = 0; day <= 18; day++) {
            require(OceanCreatureSpawner.leviathanDue(day, -1) == (day == 6 || day == 12 || day == 18), "period");
            require(!OceanCreatureSpawner.leviathanDue(day, day), "repeat leviathan");
        }
        System.out.println("Encounter snapshot, slot ownership, dimensions, daily cap and event period passed");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
