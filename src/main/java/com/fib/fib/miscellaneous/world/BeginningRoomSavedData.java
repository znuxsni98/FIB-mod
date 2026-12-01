package com.fib.fib.miscellaneous.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 开局初始房间（{@code fibstructure:beginning_room}）的生成状态持久化。
 *
 * <p>替代原 KubeJS 脚本中的 {@code server.persistentData.create_beginning_room}，
 * 保证每个存档只在首次开服时放置一次。</p>
 */
public class BeginningRoomSavedData extends SavedData {

    private static final String DATA_NAME = "fib_mod_beginning_room";
    private static final String KEY_PLACED = "beginning_room_placed";

    private boolean placed = false;

    public BeginningRoomSavedData() {
    }

    /** 获取或创建主世界存档中的初始房间状态记录。 */
    public static BeginningRoomSavedData get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(
                BeginningRoomSavedData::load,
                BeginningRoomSavedData::new,
                DATA_NAME);
    }

    public static BeginningRoomSavedData load(CompoundTag tag) {
        BeginningRoomSavedData data = new BeginningRoomSavedData();
        data.placed = tag.getBoolean(KEY_PLACED);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putBoolean(KEY_PLACED, this.placed);
        return tag;
    }

    public boolean isPlaced() {
        return this.placed;
    }

    public void markPlaced() {
        if (!this.placed) {
            this.placed = true;
            setDirty();
        }
    }
}
