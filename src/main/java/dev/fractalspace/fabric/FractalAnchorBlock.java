package dev.fractalspace.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Consumer;

/** Non-solid trigger block. The actual solid geometry is the world-space Mandelbulb volume. */
public final class FractalAnchorBlock extends Block {
    private static volatile Consumer<BlockPos> clientRemovalListener;

    public FractalAnchorBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    /** Client initializer installs this callback without making common code depend on client classes. */
    public static void setClientRemovalListener(Consumer<BlockPos> listener) {
        clientRemovalListener = listener;
    }

    @Override
    protected void onRemove(BlockState oldState, Level level, BlockPos pos,
                            BlockState newState, boolean movedByPiston) {
        super.onRemove(oldState, level, pos, newState, movedByPiston);
        if (level.isClientSide && !newState.is(this)) {
            Consumer<BlockPos> listener = clientRemovalListener;
            if (listener != null) listener.accept(pos.immutable());
        }
    }
}
