package com.fib.fib.datagen;

import com.fib.fib.FIBMod;
import com.fib.fib.init.block.ModBlocks;
import net.minecraft.core.Direction;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.client.model.generators.BlockStateProvider;
import net.minecraftforge.client.model.generators.ModelFile;
import net.minecraftforge.client.model.generators.MultiPartBlockStateBuilder;
import net.minecraftforge.common.data.ExistingFileHelper;
import net.minecraftforge.registries.RegistryObject;

public class ModBlockStateProvider extends BlockStateProvider {
    public ModBlockStateProvider(PackOutput output, ExistingFileHelper exFileHelper) {
        super(output, FIBMod.MOD_ID, exFileHelper);
    }

    @Override
    protected void registerStatesAndModels() {
        //生成方块状态文件

        //BB模型
        simpleBlockWithoutBlockModel(ModBlocks.BOWL_BLOCK);
        simpleBlockWithoutBlockModel(ModBlocks.CRATE);
        simpleBlockWithoutBlockModel(ModBlocks.TRASH_CAN);
        simpleBlockWithoutBlockModel(ModBlocks.OIL_DRUM);
        simpleBlockWithoutBlockModel(ModBlocks.VAULT_WALL);
        simpleBlockWithoutBlockModel(ModBlocks.VAULT_GATE);
        simpleBlockWithoutBlockModel(ModBlocks.RU_MENG_DOLL);

        //4向
        customHorizontalBlock(ModBlocks.CORPSE_1);
        customHorizontalBlock(ModBlocks.CORPSE_2);
        customHorizontalBlock(ModBlocks.ICE_MAKER);
        customHorizontalBlock(ModBlocks.RADIO_STATION);
        customHorizontalBlock(ModBlocks.SCIENTISTS_EXPERIMENTAL_PLATFORM);
        customHorizontalBlock(ModBlocks.ENGINEER_WORKBENCH);

        //6向
        customDirectionalLitBlock(ModBlocks.RTG, "rtg", "rtg_lit");
        //旋转警示灯不是 6 向方块：它继承 FaceAttachedHorizontalDirectionalBlock，
        //FACING 只有 4 个值，用 directionalBlock 会因取不到 up/down 而抛 IllegalArgumentException。
        customFaceHorizLitBlock(ModBlocks.ROTATING_WARNING_LIGHT, "rotating_warning_light");

        //围栏
        customFence(ModBlocks.CHAIN_LINK_FENCE, "chain_link_fence");
    }


    private <T extends Block> void customFence(RegistryObject<T> block, String name) {
        ModelFile modelPost = models().getExistingFile(modLoc("block/" + name + "_post"));
        ModelFile modelSide = models().getExistingFile(modLoc("block/" + name +  "_side"));

        MultiPartBlockStateBuilder builder = getMultipartBuilder(block.get())
                .part().modelFile(modelPost).addModel().end();
        PipeBlock.PROPERTY_BY_DIRECTION.entrySet().forEach(e -> {
            Direction direction = e.getKey();
            if (direction.getAxis().isHorizontal()) {
                builder.part().modelFile(modelSide).rotationY(((int) direction.toYRot() + 180) % 360).addModel()
                        .condition(e.getValue(), true);
            }
        });

        simpleBlockItem(block.get(), models().getExistingFile(modLoc("block/" + name)));
    }

    private <T extends Block> void customHorizontalBlock(RegistryObject<T> block) {
        ResourceLocation model = modLoc("block/" + block.getId().getPath());
        horizontalBlock(block.get(), models().getExistingFile(model));
        simpleBlockItem(block.get(), models().getExistingFile(model));
    }

    /**
     * 贴面式水平朝向 + 双模型（灭/亮），用于旋转警示灯。
     * <p>
     * 该方块是 {@code FaceAttachedHorizontalDirectionalBlock}：{@code FACE}（floor/wall/ceiling）
     * × {@code FACING}（四向）× {@code LIT}。Forge 的 {@code horizontalFaceBlock} 正好按
     * {@code rotationX = FACE.ordinal()*90} + {@code rotationY = facing + (ceiling ? 180 : 0)}
     * 生成，与手写 blockstate 的 24 个变体完全等价。
     * <p>
     * 注意：{@code angleOffset} 必须保持默认的 180，模型才是「正面朝向玩家放置方向」。
     */
    private <T extends Block> void customFaceHorizLitBlock(RegistryObject<T> block, String baseName) {
        ModelFile off = models().getExistingFile(modLoc("block/" + baseName));
        ModelFile lit = models().getExistingFile(modLoc("block/" + baseName + "_lit"));
        horizontalFaceBlock(block.get(), state -> state.getValue(BlockStateProperties.LIT) ? lit : off);
        simpleBlockItem(block.get(), lit);
    }

    /**
     * 6 向 + 双模型（灭/亮）的方块，用于 RTG。
     * <p>
     * 不能直接用 {@code directionalBlock(block, model)}：那个重载会让所有状态共用同一个模型，
     * {@code lit=true} 拿不到自发光模型。这里走 {@code Function<BlockState, ModelFile>} 重载，
     * 由 {@code lit} 选模型，朝向的 x/y 旋转仍由 Forge 按 {@code FACING} 统一生成，
     * 从而保证 up=无旋转、down=x:180、四向=x:90(+y)，与 {@code lightning_rod} / {@code end_rod} 一致。
     */
    private <T extends Block> void customDirectionalLitBlock(RegistryObject<T> block, String offModel, String litModel) {
        ModelFile off = models().getExistingFile(modLoc("block/" + offModel));
        ModelFile lit = models().getExistingFile(modLoc("block/" + litModel));
        directionalBlock(block.get(), state -> state.getValue(BlockStateProperties.LIT) ? lit : off);
        // 物品栏沿用自发光模型，和手写的 models/item/rtg.json 保持一致
        simpleBlockItem(block.get(), lit);
    }

    private <T extends Block> void simpleBlockWithoutBlockModel(RegistryObject<T> block) {
        ResourceLocation model = modLoc("block/" + block.getId().getPath());
        simpleBlock(block.get(), models().getExistingFile(model));
        simpleBlockItem(block.get(), models().getExistingFile(model));
    }
}
