package com.godorigin;

import com.godorigin.client.ClientState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;

public final class Net {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GodOrigin.ID, "main"), () -> VERSION, VERSION::equals, VERSION::equals);

    public static final byte GOD_ON = 0, GOD_OFF = 1, BEAM = 2, ULTIMATE = 3;

    public record State(int entityId, byte type) {}
    public record Box(double x, double y, double z, float width, float height) {}
    public record Erased(List<Box> boxes) {}

    static void register() {
        CHANNEL.registerMessage(0, State.class,
                (m, buf) -> {
                    buf.writeVarInt(m.entityId());
                    buf.writeByte(m.type());
                },
                buf -> new State(buf.readVarInt(), buf.readByte()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                            () -> () -> ClientState.handle(m.entityId(), m.type())));
                    ctx.get().setPacketHandled(true);
                });
        CHANNEL.registerMessage(1, Erased.class,
                (m, buf) -> {
                    buf.writeVarInt(m.boxes().size());
                    for (Box b : m.boxes()) {
                        buf.writeDouble(b.x());
                        buf.writeDouble(b.y());
                        buf.writeDouble(b.z());
                        buf.writeFloat(b.width());
                        buf.writeFloat(b.height());
                    }
                },
                buf -> {
                    int n = buf.readVarInt();
                    List<Box> list = new ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        list.add(new Box(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat()));
                    }
                    return new Erased(list);
                },
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                            () -> () -> ClientState.erased(m.boxes())));
                    ctx.get().setPacketHandled(true);
                });
    }

    static void send(ServerPlayer about, byte type) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> about), new State(about.getId(), type));
    }

    static void sendErased(ServerPlayer about, List<Box> boxes) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> about), new Erased(boxes));
    }
}
