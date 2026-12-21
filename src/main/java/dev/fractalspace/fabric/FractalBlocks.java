package dev.fractalspace.fabric;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Registry declarations for Fractal Space blocks and their items. */
public final class FractalBlocks {
    private FractalBlocks() {}

    /*
     * Minecraft 1.21.2+ requires registry keys to be attached to both block
     * and item properties before constructing the objects. Without these
     * keys BlockBehaviour.Properties.effectiveDrops() throws "Block id not set"
     * during class initialization (before the client window is created).
     */
    public static final ResourceKey<Block> FRACTAL_ANCHOR_KEY = ResourceKey.create(
            Registries.BLOCK,
            Identifier.fromNamespaceAndPath(FractalSpaceMod.MOD_ID, "fractal_anchor")
    );

    public static final ResourceKey<Item> FRACTAL_ANCHOR_ITEM_KEY = ResourceKey.create(
            Registries.ITEM,
            Identifier.fromNamespaceAndPath(FractalSpaceMod.MOD_ID, "fractal_anchor")
    );

    public static final Block FRACTAL_ANCHOR = Registry.register(
            BuiltInRegistries.BLOCK,
            FRACTAL_ANCHOR_KEY,
            new FractalAnchorBlock(BlockBehaviour.Properties.of()
                    .strength(1.5F)
                    .noCollision()
                    .noOcclusion()
                    .setId(FRACTAL_ANCHOR_KEY))
    );

    public static final Item FRACTAL_ANCHOR_ITEM = Registry.register(
            BuiltInRegistries.ITEM,
            FRACTAL_ANCHOR_ITEM_KEY,
            new BlockItem(FRACTAL_ANCHOR, new Item.Properties()
                    .useBlockDescriptionPrefix()
                    .setId(FRACTAL_ANCHOR_ITEM_KEY))
    );

    public static void initialize() {
        // Static fields register the block and its item. Add the anchor to the
        // vanilla Ingredients tab so survival/creative testers can find it.
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.INGREDIENTS)
                .register(entries -> entries.accept(FRACTAL_ANCHOR_ITEM));
    }
}
