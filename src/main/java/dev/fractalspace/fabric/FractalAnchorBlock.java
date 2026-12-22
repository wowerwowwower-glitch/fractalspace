package dev.fractalspace.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;

import java.util.function.Consumer;

/** Non-solid trigger block. The actual solid geometry is the world-space Mandelbulb volume. */
public final class FractalAnchorBlock extends Block {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static volatile Consumer<BlockPos> clientRemovalListener;

    public FractalAnchorBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    /** Client initializer installs this callback without making common code depend on client classes. */
    public static void setClientRemovalListener(Consumer<BlockPos> listener) {
        clientRemovalListener = listener;
    }

    @Override
    public void destroy(LevelAccessor level, BlockPos pos, BlockState state) {
        super.destroy(level, pos, state);
        if (level.isClientSide()) {
            Consumer<BlockPos> listener = clientRemovalListener;
            if (listener != null) listener.accept(pos.immutable());
        }
    }
}
