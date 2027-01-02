package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.client.style.StyleArea;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.ui.Canvas;
import com.drehverschluss.lexiscope.data.MobEntry.Model;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedMap;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EnderDragonRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The turning boss. It only exists here: it never enters the world, never ticks and makes no sound. */
final class MobModel {
    /** How far the camera looks down, so that the feet match the round pedestal. */
    private static final float TILT = 8;
    /** The angle it starts with, seconds for a whole turn, and how long it stays as the player has turned it. */
    private static final float START = -25, TURN = 24;
    private static final long PAUSE = 4000;
    /** Small mobs don't fill the whole arch: at most so many GUI pixels for a block. */
    private static final float MOST = 70, MOST_NORMAL = 50;
    /** A normal mob only gets this share of the arch, so that bosses look like bosses. The larger it really is (in blocks), the more. */
    private static final float SHARE_LEAST = 0.45F, SHARE_MOST = 0.85F, SHARE_START = 0.4F, SHARE_PER_BLOCK = 0.11F;
    private static final float ROOM = 0.96F;
    /** A boss fills the arch when it looks out of it. Seen from the side, a long tail or neck may go on behind the pillars, but never more than this share of the radius stays inside. */
    private static final float SHARE_INSIDE = 0.65F;
    /** Half a second apart. */
    private static final int MOMENTS = 6;
    /** Ticks before the first of them. Some mobs rise out of the ground when they appear, and only stand there after that. */
    private static final int[] BEFORE = {1200, 800, 400, 200, 100, 40};
    /** If more of a mob than this is below its feet, it swims or hangs there. Less than that sticks in the ground, like the sword of somebody who leans on it. */
    private static final float SHARE_BELOW = 0.03F, DEEP = 0.5F;

    /**
     * How far a model reaches.
     *
     * @param y what stands on the pedestal: the ground, or the lowest point of mobs that float or swim
     * @param radius when turning
     * @param front to the sides, when it looks at the player
     * @param isInGround something of it is below {@code y}
     */
    private record Bounds(float x, float y, float z, float radius, float front, float height, boolean isInGround) {}

    /** Measured once, until the resource packs change. */
    private static final Map<EntityType<?>, Bounds> BOUNDS = new HashMap<>();

    private final Map<EntityType<?>, Optional<LivingEntity>> mobs = new HashMap<>();
    /** Own buffers: whatever a broken model leaves behind is thrown away with them. Null while the screen is closed. */
    @Nullable
    private ByteBufferBuilder memory;
    /** The glint is drawn together with what it is on, so it needs a buffer of its own, as in the game. Without one every mob with an enchanted item is broken. */
    private final List<ByteBufferBuilder> glints = new ArrayList<>();
    private MultiBufferSource.BufferSource buffers;
    @Nullable
    private EntityType<?> shown;
    private float angle;
    private long last, touched;

    static void forgetSizes() {
        BOUNDS.clear();
    }

    void close() {
        if (memory != null) memory.close();
        memory = null;
        glints.forEach(ByteBufferBuilder::close);
        glints.clear();
        // The game remembers the last dragon it has drawn. Ours knows the world, and nobody needs that one any more after leaving it.
        mobs.values().stream().flatMap(Optional::stream).filter(mob -> mob instanceof EnderDragon).forEach(mob -> {
            if ((Object) Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(mob) instanceof EnderDragonRenderer renderer) renderer.model.prepareMobModel(null, 0, 0, 0);
        });
    }

    private void open() {
        SequencedMap<RenderType, ByteBufferBuilder> own = new LinkedHashMap<>();
        for (RenderType type : List.of(RenderType.armorEntityGlint(), RenderType.glint(), RenderType.glintTranslucent(), RenderType.entityGlint(), RenderType.entityGlintDirect())) {
            own.put(type, new ByteBufferBuilder(type.bufferSize()));
        }
        glints.addAll(own.values());
        buffers = MultiBufferSource.immediateWithBuffers(own, memory = new ByteBufferBuilder(1536));
    }

    void turn(double pixels) {
        angle += (float) pixels;
        touched = Util.getMillis();
    }

    void draw(Canvas canvas, EntityType<?> type, boolean isBoss, Model file) {
        long now = Util.getMillis();
        // The same screen can come back, for example after the choice of a style.
        if (memory == null) open();
        if (shown != type) {
            shown = type;
            angle = START;
            touched = 0;
        } else if (now - touched > PAUSE) angle += (now - last) * 360F / (TURN * 1000);
        last = now;
        mobs.computeIfAbsent(type, MobModel::create).ifPresentOrElse(mob -> {
            Canvas.Rect place = canvas.area(StyleArea.MODEL);
            canvas.clip(place);
            try {
                Bounds bounds = BOUNDS.computeIfAbsent(type, one -> measure(mob, now));
                pose(mob, now);
                draw(canvas, place, mob, bounds, isBoss, file, now % 50 / 50F);
            } catch (Exception | LinkageError | StackOverflowError | AssertionError e) {
                broken(type, e);
                mobs.put(type, Optional.empty());
                close();
            } finally {
                canvas.unclip();
            }
        }, () -> placeholder(canvas, type));
    }

    private static Optional<LivingEntity> create(EntityType<?> type) {
        try {
            if (type.create(Minecraft.getInstance().level) instanceof LivingEntity mob) return Optional.of(mob);
        } catch (Exception | LinkageError | StackOverflowError | AssertionError e) {
            broken(type, e);
        }
        return Optional.empty();
    }

    private static void broken(EntityType<?> type, Throwable error) {
        Constants.LOG.warn("Lexiscope: no picture of {}, its mod throws an error: {}", EntityType.getKey(type), error.toString());
        Constants.LOG.debug("Lexiscope: details", error);
    }

    /** Moves the idle animation on, without a tick. */
    private static void pose(LivingEntity mob, long now) {
        mob.tickCount = (int) (now / 50 % 1_000_000);
        mob.yBodyRot = mob.yBodyRotO = mob.yHeadRot = mob.yHeadRotO = mob.yRotO = 180;
        mob.setYRot(180);
        if (mob instanceof EnderDragon dragon) { // its wings only move in a tick of its own, one beat takes about two seconds
            dragon.oFlapTime = mob.tickCount * 0.025F;
            dragon.flapTime = dragon.oFlapTime + 0.025F;
        }
    }

    private static void render(LivingEntity mob, float partial, PoseStack pose, MultiBufferSource buffers) {
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        dispatcher.setRenderShadow(false);
        try {
            dispatcher.render(mob, 0, 0, 0, 0, partial, pose, buffers, LightTexture.FULL_BRIGHT);
        } finally {
            dispatcher.setRenderShadow(true);
        }
    }

    private void draw(Canvas canvas, Canvas.Rect place, LivingEntity mob, Bounds bounds, boolean isBoss, Model file, float partial) {
        float tilt = TILT * Mth.DEG_TO_RAD;
        int footX = canvas.size(canvas.style.pedestalX()), footY = canvas.size(canvas.style.pedestalY());
        float aside = Math.min(footX - place.x(), place.right() - footX), radius = isBoss ? Math.max(bounds.front, SHARE_INSIDE * bounds.radius) : bounds.radius;
        float size = Math.min(aside / radius, (footY - place.y()) / (bounds.height * Mth.cos(tilt) + radius * Mth.sin(tilt))) * ROOM;
        if (!isBoss) size *= Mth.clamp(SHARE_START + SHARE_PER_BLOCK * Math.max(bounds.height, bounds.radius * 1.5F), SHARE_LEAST, SHARE_MOST);
        size = Math.min(size, (isBoss ? MOST : MOST_NORMAL) * canvas.scale) * file.scale();

        Quaternionf turned = new Quaternionf().rotateZ(Mth.PI).rotateX(-tilt).rotateY((angle + file.rotation()) * Mth.DEG_TO_RAD);
        Vector3f foot = turned.transform(new Vector3f(-bounds.x, -bounds.y, -bounds.z));
        PoseStack pose = new PoseStack();
        pose.mulPose(canvas.graphics.pose().last().pose());
        // "offset" is in blocks, to the right and up. The depth stays between the background and the hover texts.
        pose.translate(footX + file.offset().get(0) * size, footY - file.offset().get(1) * size, 150);
        pose.scale(size, size, -size / canvas.scale);
        pose.translate(foot.x, foot.y, foot.z);
        pose.mulPose(turned);
        canvas.graphics.flush();
        // Nobody sees what is in the ground. The pedestal is no ground, so it ends where the nearest point of the ground would be.
        if (bounds.isInGround) canvas.clip(new Canvas.Rect(place.x(), place.y(), place.width(), Math.min(place.height(), Math.round(footY + bounds.radius * Mth.sin(tilt) * size) - place.y())));
        Lighting.setupForEntityInInventory();
        try {
            RenderSystem.runAsFancy(() -> render(mob, partial, pose, buffers));
            buffers.endBatch();
        } finally {
            Lighting.setupFor3DItems();
            if (bounds.isInGround) canvas.unclip();
        }
    }

    /**
     * Draws the mob into nothing and looks how far it reaches. Its hitbox says little about that: a dragon is much wider, a squid lies below it. Several moments
     * of its idle animation count, so that the size does not depend on the moment it was measured.
     */
    private static Bounds measure(LivingEntity mob, long now) {
        // The animations of some mods remember when they have begun, so the time only ever goes on, up to the moment in which the mob is drawn.
        for (int before : BEFORE) {
            pose(mob, now - before * 50L);
            render(mob, 0, new PoseStack(), type -> new Pen((x, y, z) -> {}));
        }
        FloatArrayList points = new FloatArrayList();
        for (int moment = 0; moment < MOMENTS; moment++) {
            pose(mob, now + moment * 500L);
            render(mob, 0, new PoseStack(), type -> new Pen((x, y, z) -> {
                // Mods also draw parts that are nowhere, as long as the mob is not in the world.
                if (!Float.isFinite(x + y + z)) return;
                points.add(x);
                points.add(y);
                points.add(z);
            }));
        }
        if (points.isEmpty()) return new Bounds(0, 0, 0, Math.max(0.1F, mob.getBbWidth()), Math.max(0.1F, mob.getBbWidth()), Math.max(0.1F, mob.getBbHeight()), false);
        float[] low = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, high = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        int deep = 0;
        for (int i = 0; i < points.size(); i++) {
            low[i % 3] = Math.min(low[i % 3], points.getFloat(i));
            high[i % 3] = Math.max(high[i % 3], points.getFloat(i));
            if (i % 3 == 1 && points.getFloat(i) < -DEEP) deep++;
        }
        boolean isInGround = low[1] < 0 && deep * 3 <= points.size() * SHARE_BELOW;
        float x = (low[0] + high[0]) / 2, y = isInGround ? 0 : low[1], z = (low[2] + high[2]) / 2, radius = 0.1F, front = 0.1F;
        float cos = Mth.cos(START * Mth.DEG_TO_RAD), sin = Mth.sin(START * Mth.DEG_TO_RAD);
        for (int i = 0; i < points.size(); i += 3) {
            float right = points.getFloat(i) - x, back = points.getFloat(i + 2) - z;
            radius = Math.max(radius, (float) Math.hypot(right, back));
            front = Math.max(front, Math.max(Math.abs(right), Math.max(Math.abs(right * cos + back * sin), Math.abs(right * cos - back * sin))));
        }
        return new Bounds(x, y, z, radius, front, Math.max(0.1F, high[1] - y), isInGround);
    }

    private interface Point {
        void at(float x, float y, float z);
    }

    private record Pen(Point point) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            point.at(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }

    private static void placeholder(Canvas canvas, EntityType<?> type) {
        Canvas.Rect area = canvas.area(StyleArea.MODEL);
        int width = area.width() * 2 / 3, line = canvas.lineHeight(canvas.text), height = 3 * line;
        Canvas.Rect box = new Canvas.Rect(area.x() + (area.width() - width) / 2, area.y() + (area.height() - height) / 2, width, height);
        canvas.box(box, StyleColor.NO_MODEL_FILL, StyleColor.NO_MODEL_BORDER);
        List<String> lines = List.of(canvas.fit(ScreenTexts.name(type), width - canvas.size(16), canvas.text), ScreenTexts.text("model.broken"));
        for (int i = 0; i < 2; i++) canvas.textMiddle(lines.get(i), box.x() + width / 2, box.y() + (height - line - canvas.text.capitals()) / 2 + i * line, canvas.text, StyleColor.NO_MODEL_TEXT);
    }
}
