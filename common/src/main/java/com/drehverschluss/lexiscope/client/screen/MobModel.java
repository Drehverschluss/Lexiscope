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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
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
    /** Half a second apart. */
    private static final int MOMENTS = 6;

    /** How far a model reaches: its middle, its lowest point, the radius when turning, its height. */
    private record Bounds(float x, float y, float z, float radius, float height) {}

    /** Measured once, until the resource packs change. */
    private static final Map<EntityType<?>, Bounds> BOUNDS = new HashMap<>();

    private final Map<EntityType<?>, Optional<LivingEntity>> mobs = new HashMap<>();
    /** Own buffers: whatever a broken model leaves behind is thrown away with them. Null while the screen is closed. */
    @Nullable
    private ByteBufferBuilder memory;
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
        // The game remembers the last dragon it has drawn. Ours knows the world, and nobody needs that one any more after leaving it.
        mobs.values().stream().flatMap(Optional::stream).filter(mob -> mob instanceof EnderDragon).forEach(mob -> {
            if ((Object) Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(mob) instanceof EnderDragonRenderer renderer) renderer.model.prepareMobModel(null, 0, 0, 0);
        });
    }

    void turn(double pixels) {
        angle += (float) pixels;
        touched = Util.getMillis();
    }

    void draw(Canvas canvas, EntityType<?> type, boolean isBoss, Model file) {
        long now = Util.getMillis();
        // The same screen can come back, for example after the choice of a style.
        if (memory == null) buffers = MultiBufferSource.immediate(memory = new ByteBufferBuilder(1536));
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
                Bounds bounds = BOUNDS.computeIfAbsent(type, one -> measure(mob));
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
        float aside = Math.min(footX - place.x(), place.right() - footX);
        float size = Math.min(aside / bounds.radius, (footY - place.y()) / (bounds.height * Mth.cos(tilt) + bounds.radius * Mth.sin(tilt))) * ROOM;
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
        Lighting.setupForEntityInInventory();
        try {
            RenderSystem.runAsFancy(() -> render(mob, partial, pose, buffers));
            buffers.endBatch();
        } finally {
            Lighting.setupFor3DItems();
        }
    }

    /**
     * Draws the mob into nothing and looks how far it reaches. Its hitbox says little about that: a dragon is much wider, a squid lies below it. Several moments
     * of its idle animation count, so that the size does not depend on the moment it was measured.
     */
    private static Bounds measure(LivingEntity mob) {
        float[] low = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, high = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        FloatArrayList across = new FloatArrayList();
        for (int moment = 0; moment < MOMENTS; moment++) {
            pose(mob, moment * 500L);
            render(mob, 0, new PoseStack(), type -> new Pen((x, y, z) -> {
                float[] point = {x, y, z};
                for (int i = 0; i < 3; i++) {
                    low[i] = Math.min(low[i], point[i]);
                    high[i] = Math.max(high[i], point[i]);
                }
                across.add(x);
                across.add(z);
            }));
        }
        if (across.isEmpty()) return new Bounds(0, 0, 0, Math.max(0.1F, mob.getBbWidth()), Math.max(0.1F, mob.getBbHeight()));
        float x = (low[0] + high[0]) / 2, z = (low[2] + high[2]) / 2, radius = 0.1F;
        for (int i = 0; i < across.size(); i += 2) radius = Math.max(radius, (float) Math.hypot(across.getFloat(i) - x, across.getFloat(i + 1) - z));
        return new Bounds(x, low[1], z, radius, Math.max(0.1F, high[1] - low[1]));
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
