package dev.fractalspace.fabric;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * A cell of recursive Mandelbulb space. Its cube is the addressable boundary
 * of a smaller copy; player movement crosses it through FractalPortalPhysics.
 */
public final class FractalSpaceBlock extends Block {
    public static final IntegerProperty MATERIAL = IntegerProperty.create("material", 0, 5);

    public FractalSpaceBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(MATERIAL, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MATERIAL);
    }
}
