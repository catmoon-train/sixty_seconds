package net.exmo.sixty_seconds.content.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A sealed abandoned prop; no container inventory or exploitable radioactive fuel. */
public final class NuclearWasteBarrelBlock extends Block {
    private static final VoxelShape SHAPE=Block.box(3,1,3,13,15,13);
    public NuclearWasteBarrelBlock(Properties properties) { super(properties); }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) { return SHAPE; }
}
