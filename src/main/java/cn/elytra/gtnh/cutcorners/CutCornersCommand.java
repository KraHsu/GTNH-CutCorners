package cn.elytra.gtnh.cutcorners;

import cn.elytra.gtnh.cutcorners.api.CutCornersAPI;
import cn.elytra.gtnh.cutcorners.util.ChatHelper;
import cn.elytra.gtnh.cutcorners.util.Utils;
import codechicken.lib.raytracer.RayTracer;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.interfaces.tileentity.RecipeMapWorkable;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.RecipeMap;
import net.minecraft.block.Block;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicReference;

// non-public to make CCC always be CutCornersConfig
class CutCornersCommand extends CommandBase {

    public static final CutCornersCommand INSTANCE = new CutCornersCommand();
    private static final Logger log = LogManager.getLogger(CutCornersCommand.class);

    private CutCornersCommand() {
    }

    @Override
    public String getCommandName() {
        return "cutcorners";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "command.cutcorners.usage";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] argsArray) {
        ArrayList<String> args = new ArrayList<>(Arrays.asList(argsArray));
        String s = removeFirst(args);
        try (ChatHelper.CommandSenderScope sc = ChatHelper.ofContext(sender)) {
            if (s != null) {
                if (s.equalsIgnoreCase("getMachineInfo")) {
                    AtomicIntegerArray coordRef = new AtomicIntegerArray(3);
                    AtomicReference<World> worldRef = new AtomicReference<>(null);
                    // parse coordinates
                    parseWorldCoordinate(sender, args, coordRef, worldRef);
                    int x = coordRef.get(0), y = coordRef.get(1), z = coordRef.get(2);
                    World world = worldRef.get();
                    EntityPlayer player = sender instanceof EntityPlayer ep ? ep : null;
                    // title
                    sc.text("=== ")
                        .appendText("Machine Info")
                        .color(EnumChatFormatting.AQUA)
                        .bold(true)
                        .appendText(" ===");
                    // coordinate
                    sc.textFormatted("X/Y/Z: %s/%s/%s", x, y, z)
                        .color(EnumChatFormatting.YELLOW)
                        .underlined(true)
                        .clickEventSuggestMessage(String.format("/tp @p %s %s %s", x, y, z));
                    // block name
                    Block b = world.getBlock(x, y, z);
                    sc.text("[Block Name]").color(EnumChatFormatting.WHITE);
                    sc.translate(b.getUnlocalizedName() + ".name")
                        .color(EnumChatFormatting.GRAY);
                    // block item form
                    try {
                        ItemStack item;
                        // since we passed a null to the target, it's likely to throw.
                        item = b.getPickBlock(null, world, x, y, z, player);
                        if (item != null) {
                            sc.text("[Item Name]").color(EnumChatFormatting.WHITE);
                            sc.translate(item.getUnlocalizedName() + ".name")
                                .color(EnumChatFormatting.GRAY);
                        }
                    } catch (Throwable ignored) {
                    }
                    // tile
                    TileEntity te = world.getTileEntity(x, y, z);
                    if (te instanceof IGregTechTileEntity gte) {
                        IMetaTileEntity mte = gte.getMetaTileEntity();
                        do { // do-while(false) for break to quickly jump out of this section.
                            sc.text("[GregTech: MetaTileEntity]")
                                .color(EnumChatFormatting.WHITE)
                                .bold(true);
                            if (mte == null) {
                                sc.text("This block doesn't have a valid MetaTileEntity instance!")
                                    .color(EnumChatFormatting.RED);
                                break;
                            }
                            sc.text("[MTE Name]").color(EnumChatFormatting.WHITE);
                            sc.translate(mte.getMetaName()).color(EnumChatFormatting.GRAY);
                            Class<? extends IMetaTileEntity> mteClass = mte.getClass();
                            sc.text("[MTE Class]").color(EnumChatFormatting.WHITE);
                            sc.text(mteClass.getCanonicalName())
                                .color(EnumChatFormatting.GRAY)
                                .underlined(true)
                                .clickEventSuggestMessage(mteClass.getCanonicalName());
                            if (mte instanceof RecipeMapWorkable recipeMapWorkable) {
                                sc.text("[MTE Recipe Map Workable]").color(EnumChatFormatting.WHITE);
                                List<RecipeMap<?>> allRecipeMaps =
                                    Utils.toList(recipeMapWorkable.getAvailableRecipeMaps());
                                RecipeMap<?> currRecipeMap = recipeMapWorkable.getRecipeMap();
                                switch (allRecipeMaps.size()) {
                                    case 0 -> sc.text("No available recipe maps?!")
                                        .color(EnumChatFormatting.GRAY)
                                        .italic(true);
                                    case 1 -> sc.translate(allRecipeMaps.get(0).unlocalizedName)
                                        .color(EnumChatFormatting.GRAY)
                                        .bold(true);
                                    default -> {
                                        for (RecipeMap<?> recipeMap : allRecipeMaps) {
                                            sc.translate(recipeMap.unlocalizedName)
                                                .color(EnumChatFormatting.GRAY)
                                                .bold(recipeMap == currRecipeMap);
                                        }
                                    }
                                }
                            }
                            if (mte instanceof MTEBasicMachine || mte instanceof MTEMultiBlockBase) {
                                sc.textFormatted("[Runtime processing] %sx", cn.elytra.gtnh.cutcorners.runtime.RuntimeProgress.speed());
                            }
                        } while (false);
                    }
                } else if (s.equalsIgnoreCase("reload")) {
                    try {
                        CutCornersAPI.reloadConfig();
                        sc.text("Success!").color(EnumChatFormatting.GREEN);
                    } catch (Exception e) {
                        log.error("Failed to reload", e);
                        sc.text("Something went wrong!").color(EnumChatFormatting.RED);
                    }
                }
            } else {
                helpMessage(sender);
            }
        }
    }

    private void helpMessage(ICommandSender sender) {
        String[] messages = {"== CutCorners Commands ==", "/cutcorners getMachineInfo [<x> <y> <z> [dim]]",
            "/cutcorners reload"};

        for (String message : messages) {
            sender.addChatMessage(new ChatComponentText(message));
        }
    }

    @Nullable
    protected static String removeFirst(List<String> list) {
        return list.isEmpty() ? null : list.remove(0);
    }

    /// parse a world coordinate from either sender or args.
    protected static void parseWorldCoordinate(ICommandSender sender, List<String> args, AtomicIntegerArray coordinate,
                                               AtomicReference<World> world) {
        switch (args.size()) {
            case 0 -> { // no more coordinates, we do raytrace.
                if (sender instanceof EntityPlayer player) {
                    World playerWorld = player.worldObj;
                    if (playerWorld == null) {
                        throw new CommandException("Unable to determine the world");
                    }
                    world.set(playerWorld);
                    MovingObjectPosition mop = RayTracer.reTrace(playerWorld, player);
                    if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
                        throw new CommandException("Not a valid block target");
                    }
                    coordinate.set(0, mop.blockX);
                    coordinate.set(1, mop.blockY);
                    coordinate.set(2, mop.blockZ);
                } else {
                    throw new CommandException("You must be a player to use raytrace");
                }
            }
            case 1 -> throw new CommandException("Missing y and z");
            case 2 -> throw new CommandException("Missing z");
            default -> { // more than or equals to 3
                coordinate.set(0, parseInt(sender, removeFirst(args)));
                coordinate.set(1, parseInt(sender, removeFirst(args)));
                coordinate.set(2, parseInt(sender, removeFirst(args)));
                if (!args.isEmpty()) { // optional dim argument
                    int dim = parseInt(sender, removeFirst(args));
                    MinecraftServer server = MinecraftServer.getServer();
                    World dimWorld = (server != null && DimensionManager.isDimensionRegistered(dim))
                        ? server.worldServerForDimension(dim)
                        : null;
                    if (dimWorld == null) {
                        throw new CommandException("Unknown dimension: %s", dim);
                    }
                    world.set(dimWorld);
                } else if (sender instanceof EntityPlayer player) {
                    world.set(player.worldObj);
                } else {
                    throw new CommandException(
                        "Unable to determine the dimension. You must either be a player or provide [dim] argument");
                }
            }
        }
        if (world.get() == null) {
            throw new CommandException("Unable to determine the world");
        }
    }
}
