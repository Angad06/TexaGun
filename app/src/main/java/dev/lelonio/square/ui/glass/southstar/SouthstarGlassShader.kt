/*
 * Adapted from southstar21dev/southstar21-patches
 * (https://github.com/southstar21dev/southstar21-patches) — Apache License 2.0.
 *
 * Uses the smooth t^5 * (4 - 3t) convex bend profile and NaN-safe sdRoundRect
 * gradient from GlassShaders.java / LiquidGlassLens.java.
 */
package dev.lelonio.square.ui.glass.southstar

import android.os.Build
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.util.fastCoerceAtMost
import dev.lelonio.square.ui.glass.backdrop.BackdropEffectScope
import dev.lelonio.square.ui.glass.backdrop.effects.effect
import dev.lelonio.square.ui.glass.backdrop.internal.RuntimeShaderEffect
import dev.lelonio.square.ui.glass.backdrop.isRuntimeShaderSupported
import kotlin.math.cos
import kotlin.math.sin

internal const val SOUTHSTAR_GLASS_AGSL = """
uniform shader content;
uniform float2 uSize;
uniform float2 uOffset;
uniform float uRadius;
uniform float uBezel;
uniform float uStrength;
uniform float uDispersion;
uniform float uSaturation;
uniform float4 uWash;
uniform float uBodyShade;
uniform float uEdgeShade;
uniform float uRimIntensity;
uniform float uGlint;
uniform float2 uLight;

float sdRoundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float2 safeGrad(float2 p, float2 b, float r) {
    float e = 0.75;
    float2 g = float2(
        sdRoundRect(p + float2(e, 0.0), b, r) - sdRoundRect(p - float2(e, 0.0), b, r),
        sdRoundRect(p + float2(0.0, e), b, r) - sdRoundRect(p - float2(0.0, e), b, r)
    );
    float len = length(g);
    return len > 1e-4 ? (g / len) : float2(0.0, -1.0);
}

half4 main(float2 coord) {
    float2 halfSize = uSize * 0.5;
    float2 p = (coord - uOffset) - halfSize;
    float radius = min(uRadius, min(halfSize.x, halfSize.y));
    float d = sdRoundRect(p, halfSize, radius);
    float coverage = clamp(0.5 - d, 0.0, 1.0);
    if (coverage <= 0.0) return half4(0.0);

    float2 n = safeGrad(p, halfSize, radius);
    float safeBezel = max(uBezel, 1.0);
    float t = clamp(1.0 + d / safeBezel, 0.0, 1.0);
    // southstar21 signature convex bend profile: finite slope at the rim.
    float t2 = t * t;
    float bend = t2 * t2 * t * (4.0 - 3.0 * t);

    float2 src = coord + n * bend * uStrength;
    float2 fringe = n * bend * uDispersion;

    half4 col;
    if (uDispersion > 0.01) {
        half4 r1 = content.eval(src + fringe);
        half4 r2 = content.eval(src + fringe * 0.5);
        half4 g0 = content.eval(src);
        half4 b1 = content.eval(src - fringe * 0.5);
        half4 b2 = content.eval(src - fringe);
        col.r = 0.5 * (r1.r + r2.r);
        col.g = g0.g;
        col.b = 0.5 * (b1.b + b2.b);
        col.a = g0.a;
    } else {
        col = content.eval(src);
    }

    // Saturation boost / vibrance before tint wash.
    float luma = dot(float3(col.rgb), float3(0.2126, 0.7152, 0.0722));
    col.rgb = half3(clamp(mix(float3(luma), float3(col.rgb), uSaturation), 0.0, 1.0));

    // Milk / colour tint wash.
    col.rgb = mix(col.rgb, half3(uWash.rgb), half(clamp(uWash.a, 0.0, 1.0)));
    col.a = mix(col.a, half(1.0), half(clamp(uWash.a, 0.0, 1.0)));

    // Body shade (works smoothly on both light and dark modes).
    if (uBodyShade > 0.001) {
        float bodyLuma = dot(float3(col.rgb), float3(0.2126, 0.7152, 0.0722));
        float shadeFactor = clamp(uBodyShade * (0.30 + 0.70 * bodyLuma), 0.0, 0.92);
        col.rgb *= half(1.0 - shadeFactor);
    }

    // Inner bevel edge shade / meniscus volume.
    float rim = smoothstep(0.45, 1.0, t);
    float lower = smoothstep(0.0, max(halfSize.y, 1.0), p.y) * rim;
    if (uEdgeShade > 0.001) {
        float edgeDark = clamp(uEdgeShade * (rim * 0.35 + lower * 0.65), 0.0, 0.75);
        col.rgb *= half(1.0 - edgeDark);
    }

    // Directional specular rim light + opposite bounce glint.
    float ndl = dot(n, uLight);
    float specMain = pow(max(ndl, 0.0), 2.2);
    float specOpp = 0.52 * pow(max(-ndl, 0.0), 2.2);
    float glintBand = smoothstep(0.72, 1.0, t) * uGlint * 0.22 * (0.5 + 0.5 * abs(ndl));
    float hairline = smoothstep(0.88, 1.0, t) * uRimIntensity * 0.26;
    half shine = half(clamp(rim * (specMain + specOpp) * uRimIntensity * 0.75 + glintBand + hairline, 0.0, 0.95));

    col.a = max(col.a, shine);
    col.rgb = clamp(col.rgb + half3(shine), half3(0.0), half3(col.a));
    return col * half(coverage);
}
"""

/**
 * Applies the southstar21-patches Liquid Glass shader directly in the backdrop effect chain.
 */
fun BackdropEffectScope.southstarGlassMaterial(
    bezelPx: Float,
    strengthPx: Float,
    dispersionPx: Float,
    saturation: Float,
    washColor: Color,
    bodyShade: Float,
    edgeShade: Float,
    rimIntensity: Float,
    glint: Float,
    lightAngleRad: Float,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !isRuntimeShaderSupported()) return
    if (size.width <= 0f || size.height <= 0f) return

    val shader = runCatching {
        obtainRuntimeShader("SouthstarGlass", SOUTHSTAR_GLASS_AGSL)
    }.getOrNull() ?: return

    val radius = (shape as? CornerBasedShape)
        ?.topStart?.toPx(size, this)
        ?.times(contentScale)
        ?.fastCoerceAtMost(size.minDimension / 2f)
        ?: (size.minDimension / 2f)

    shader.setFloatUniform("uSize", size.width, size.height)
    shader.setFloatUniform("uOffset", padding, padding)
    shader.setFloatUniform("uRadius", radius.coerceAtLeast(0f))
    shader.setFloatUniform("uBezel", bezelPx.coerceAtLeast(1f))
    shader.setFloatUniform("uStrength", strengthPx.coerceAtLeast(0f))
    shader.setFloatUniform("uDispersion", dispersionPx.coerceAtLeast(0f))
    shader.setFloatUniform("uSaturation", saturation.coerceIn(0f, 3f))
    shader.setFloatUniform(
        "uWash",
        washColor.red,
        washColor.green,
        washColor.blue,
        washColor.alpha.coerceIn(0f, 1f),
    )
    shader.setFloatUniform("uBodyShade", bodyShade.coerceIn(0f, 1f))
    shader.setFloatUniform("uEdgeShade", edgeShade.coerceIn(0f, 1f))
    shader.setFloatUniform("uRimIntensity", rimIntensity.coerceIn(0f, 2f))
    shader.setFloatUniform("uGlint", glint.coerceIn(0f, 2f))
    shader.setFloatUniform("uLight", cos(lightAngleRad), sin(lightAngleRad))

    effect(RuntimeShaderEffect(shader, "content"))
}
