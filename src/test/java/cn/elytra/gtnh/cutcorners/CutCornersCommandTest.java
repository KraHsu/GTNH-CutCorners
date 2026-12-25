package cn.elytra.gtnh.cutcorners;

import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class CutCornersCommandTest {

    private static ICommandSender stubSender() {
        return (ICommandSender) Proxy.newProxyInstance(
            ICommandSender.class.getClassLoader(),
            new Class<?>[]{ICommandSender.class},
            (proxy, method, args) -> {
                Class<?> ret = method.getReturnType();
                if (ret == boolean.class) return false;
                if (ret == int.class) return 0;
                return null;
            });
    }

    private static List<String> mutableArgs(String... items) {
        return new ArrayList<>(Arrays.asList(items));
    }

    @Test void rejectsMissingCoordinatesWithCommandException() {
        ICommandSender sender = stubSender();
        AtomicIntegerArray coord = new AtomicIntegerArray(3);
        AtomicReference<World> world = new AtomicReference<>();

        CommandException oneArg = assertThrows(CommandException.class,
            () -> CutCornersCommand.parseWorldCoordinate(sender, mutableArgs("10"), coord, world));
        assertEquals("Missing y and z", oneArg.getMessage());
        assertNull(world.get());

        CommandException twoArgs = assertThrows(CommandException.class,
            () -> CutCornersCommand.parseWorldCoordinate(sender, mutableArgs("10", "64"), coord, world));
        assertEquals("Missing z", twoArgs.getMessage());
        assertNull(world.get());
    }

    @Test void rejectsNonPlayerRaytraceAndMissingDimension() {
        ICommandSender sender = stubSender();
        AtomicIntegerArray coord = new AtomicIntegerArray(3);
        AtomicReference<World> world = new AtomicReference<>();

        assertThrows(CommandException.class,
            () -> CutCornersCommand.parseWorldCoordinate(sender, mutableArgs(), coord, world));

        assertThrows(CommandException.class,
            () -> CutCornersCommand.parseWorldCoordinate(sender, mutableArgs("1", "2", "3"), coord, world));
    }

    @Test void rejectsUnknownOrUnavailableDimensionWithoutNpe() {
        ICommandSender sender = stubSender();
        AtomicIntegerArray coord = new AtomicIntegerArray(3);
        AtomicReference<World> world = new AtomicReference<>();

        CommandException ex = assertThrows(CommandException.class,
            () -> CutCornersCommand.parseWorldCoordinate(sender, mutableArgs("1", "64", "-2", "999"), coord, world));
        assertEquals("Unknown dimension: %s", ex.getMessage());
        assertNull(world.get());
    }

    @Test void rejectsNonNumericCoordinatesAndHandlesRemoveFirst() {
        ICommandSender sender = stubSender();
        AtomicIntegerArray coord = new AtomicIntegerArray(3);
        AtomicReference<World> world = new AtomicReference<>();

        assertThrows(CommandException.class,
            () -> CutCornersCommand.parseWorldCoordinate(sender, mutableArgs("bad", "64", "0"), coord, world));

        List<String> list = mutableArgs("first", "second");
        assertEquals("first", CutCornersCommand.removeFirst(list));
        assertEquals("second", CutCornersCommand.removeFirst(list));
        assertNull(CutCornersCommand.removeFirst(list));
    }
}
