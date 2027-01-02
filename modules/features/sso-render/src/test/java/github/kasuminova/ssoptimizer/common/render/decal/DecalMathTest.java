package github.kasuminova.ssoptimizer.common.render.decal;

import org.junit.jupiter.api.Test;

import java.awt.Color;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DecalMathTest {

    @Test
    void glowColorLutMatchesVanillaFormulaAcrossFullRange() {
        for (int i = 0; i < 256; i++) {
            float value = i;
            Color expected = new Color(255, (int) (value * 0.65f), (int) (value * 0.25f), (int) value);
            Color actual = DecalMath.glowColor(i);
            assertEquals(expected, actual, "level=" + i);
            assertSame(actual, DecalMath.glowColor(value));

            int packed = DecalMath.glowRgba(i);
            assertEquals(expected.getRed(), (packed >>> 24) & 0xFF);
            assertEquals(expected.getGreen(), (packed >>> 16) & 0xFF);
            assertEquals(expected.getBlue(), (packed >>> 8) & 0xFF);
            assertEquals(expected.getAlpha(), packed & 0xFF);
        }

        assertEquals(DecalMath.glowColor(0), DecalMath.glowColor(-50.0f));
        assertEquals(DecalMath.glowColor(255), DecalMath.glowColor(400.0f));
    }

    @Test
    void geometricCooldownMatchesExpectedMeanAndNeverStalls() {
        float factor = 0.4f;
        float threshold = DecalMath.damageRegionThreshold(factor);
        int state = 0x12345678;
        int samples = 200_000;
        double sum = 0.0;

        for (int i = 0; i < samples; i++) {
            state = DecalMath.xorshift32(state);
            assertNotEquals(0, state);
            float u = DecalMath.positiveUnitFloat(state);
            assertTrue(u > 0.0f && u <= 1.0f);
            float cooldown = DecalMath.sampleGeometricCooldown(state, threshold);
            assertTrue(cooldown >= threshold);
            sum += cooldown;
        }

        double empiricalMean = sum / samples;
        double expectedMean = threshold / 0.03;
        assertEquals(expectedMean, empiricalMean, expectedMean * 0.03);
    }

    @Test
    void offscreenBrightnessCatchUpMatchesStepwiseDecay() {
        float initial = 220.0f;
        float fadeRate = 1.0f;
        float dt = 1.0f / 64.0f;
        int steps = 320; // 5 秒

        float stepwise = initial;
        for (int i = 0; i < steps; i++) {
            stepwise -= dt * DecalMath.BRIGHTNESS_DECAY_PER_SEC * fadeRate;
            if (stepwise < 0.0f) {
                stepwise = 0.0f;
            }
        }
        float analytic = DecalMath.advanceOffscreenBrightness(initial, fadeRate, steps * dt);
        assertEquals(stepwise, analytic, 1e-4f);

        // 超过完全冷却时间后归零
        assertEquals(0.0f, DecalMath.advanceOffscreenBrightness(255.0f, 1.0f, 20.0f));
        assertEquals(0.0f, DecalMath.advanceOffscreenIntensity(255.0f, 0.3f));
        assertEquals(155.0f, DecalMath.advanceOffscreenIntensity(255.0f, 0.1f), 1e-3f);
    }

    private static int floatBits(final float value) {
        return Float.floatToRawIntBits(value);
    }

    private static void assertWrapTwoPiBitwiseEqual(final float angle) {
        assertEquals(floatBits(DecalMath.wrapTwoPiReduced(angle)),
                floatBits(DecalMath.wrapTwoPi(angle)),
                "angle=" + angle + " bits=" + Integer.toHexString(floatBits(angle)));
    }

    @Test
    void wrapTwoPiMatchesLegacyReductionBitwiseOnBoundaries() {
        final float[] boundaries = {
                Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY,
                0.0f, -0.0f, Float.MIN_VALUE, -Float.MIN_VALUE,
                Float.MIN_NORMAL, -Float.MIN_NORMAL, Float.MAX_VALUE, -Float.MAX_VALUE,
                DecalMath.TWO_PI, -DecalMath.TWO_PI, DecalMath.PI, -DecalMath.PI,
                Math.nextDown(DecalMath.TWO_PI), Math.nextUp(DecalMath.TWO_PI),
                Math.nextDown(-DecalMath.TWO_PI), Math.nextUp(-DecalMath.TWO_PI),
                Math.nextDown(0.0f), Math.nextUp(0.0f),
                1.0f, -1.0f, 0.5f, -0.5f,
                2.0f * DecalMath.TWO_PI, -2.0f * DecalMath.TWO_PI,
                3.0f * DecalMath.TWO_PI, -3.0f * DecalMath.TWO_PI,
                100.0f * DecalMath.TWO_PI, -100.0f * DecalMath.TWO_PI,
                1.0e6f, -1.0e6f, 1.0e10f, -1.0e10f, 1.0e30f, -1.0e30f
        };
        for (final float angle : boundaries) {
            assertWrapTwoPiBitwiseEqual(angle);
        }
        // 快速路径 [0, TWO_PI) 必须逐位保持输入（含 -0.0f -> +0.0f 的符号规整）。
        assertEquals(0.0f, DecalMath.wrapTwoPi(0.0f));
        assertEquals(0, floatBits(DecalMath.wrapTwoPi(0.0f)));
        assertEquals(0, floatBits(DecalMath.wrapTwoPi(-0.0f)));
        assertEquals(floatBits(Math.nextDown(DecalMath.TWO_PI)),
                floatBits(DecalMath.wrapTwoPi(Math.nextDown(DecalMath.TWO_PI))));
        for (final float special : new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            assertEquals(0.0f, DecalMath.wrapTwoPi(special));
            assertEquals(0, floatBits(DecalMath.wrapTwoPi(special)));
        }
    }

    @Test
    void wrapTwoPiMatchesLegacyReductionBitwiseAcrossDeterministicSweeps() {
        // 均匀步进覆盖 [0, TWO_PI)、正负多圈区间与大幅值区。
        for (int i = 0; i < 4096; i++) {
            assertWrapTwoPiBitwiseEqual(DecalMath.TWO_PI * (i / 4096.0f));
            assertWrapTwoPiBitwiseEqual(-DecalMath.TWO_PI * (i / 4096.0f));
        }
        // 确定性伪随机位模式覆盖符号位、指数位与尾数位的任意组合。
        int state = 0x13579BDF;
        for (int i = 0; i < 200_000; i++) {
            state = DecalMath.xorshift32(state);
            final float angle = Float.intBitsToFloat(state);
            if (Float.isFinite(angle)) {
                assertWrapTwoPiBitwiseEqual(angle);
            }
        }
        // 2 的幂量级与极值邻域。
        for (int exp = -149; exp <= 127; exp++) {
            final float base = (float) Math.pow(2.0, exp);
            assertWrapTwoPiBitwiseEqual(base);
            assertWrapTwoPiBitwiseEqual(-base);
            assertWrapTwoPiBitwiseEqual(base * 1.5f);
            assertWrapTwoPiBitwiseEqual(base * DecalMath.TWO_PI);
            assertWrapTwoPiBitwiseEqual(-base * DecalMath.TWO_PI);
        }
    }

    @Test
    void fastSinAccuracyAcrossFullAndWrappedRanges() {
        for (int i = -1000; i <= 1000; i++) {
            float angle = i * 0.031f;
            float expected = (float) Math.sin(angle);
            float actual = DecalMath.fastSin(angle);
            assertEquals(expected, actual, 0.0015f, "angle=" + angle);
        }
        assertEquals(0.0f, DecalMath.fastSin(Float.NaN));
        assertEquals(0.0f, DecalMath.fastSin(Float.POSITIVE_INFINITY));
    }

    @Test
    void premultRgbaMatchesBatchQuadWriteColors() {
        Color c = new Color(200, 120, 80, 240);
        float alpha = 0.5f;
        int packed = DecalMath.packPremultRgba(c, alpha);
        assertEquals((int) (200 * alpha), (packed >>> 24) & 0xFF);
        assertEquals((int) (120 * alpha), (packed >>> 16) & 0xFF);
        assertEquals((int) (80 * alpha), (packed >>> 8) & 0xFF);
        assertEquals((int) (240 * alpha), packed & 0xFF);
    }

    @Test
    void hullStencilCenterHonorsExplicitSpritePivotAndFallsBackToHalfSize() {
        // 攻势级 288x384、center=(144, 140)，缩减 2 px 后仍须沿用精灵重心而非几何中点 (143, 191)。
        float cx = DecalModernEncoder.resolveHullStencilCenter(144.0f, 140.0f, 286.0f, true);
        float cy = DecalModernEncoder.resolveHullStencilCenter(144.0f, 140.0f, 382.0f, false);
        assertEquals(144.0f, cx);
        assertEquals(140.0f, cy);

        // 未指定重心 (-1, -1) 或单轴为 -1 时，与 Sprite.render 一致退回缩减后尺寸的一半。
        assertEquals(143.0f, DecalModernEncoder.resolveHullStencilCenter(-1.0f, -1.0f, 286.0f, true));
        assertEquals(191.0f, DecalModernEncoder.resolveHullStencilCenter(-1.0f, -1.0f, 382.0f, false));
        assertEquals(191.0f, DecalModernEncoder.resolveHullStencilCenter(144.0f, -1.0f, 382.0f, false));
    }
}
