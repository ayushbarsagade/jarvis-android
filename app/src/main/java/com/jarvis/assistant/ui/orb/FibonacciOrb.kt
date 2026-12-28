package com.jarvis.assistant.ui.orb

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

data class SpherePoint(
    val x: Float,
    val y: Float,
    val z: Float,
    val phase: Float
)

object FibonacciSphere {
    const val POINT_COUNT = 700

    val points: List<SpherePoint> by lazy {
        val goldenAngle = PI * (3.0 - sqrt(5.0))
        List(POINT_COUNT) { i ->
            val y = 1.0 - (i.toDouble() / (POINT_COUNT - 1).toDouble()) * 2.0
            val radiusAtY = sqrt((1.0 - y * y).coerceAtLeast(0.0))
            val theta = goldenAngle * i
            val x = cos(theta) * radiusAtY
            val z = sin(theta) * radiusAtY
            SpherePoint(
                x = x.toFloat(),
                y = y.toFloat(),
                z = z.toFloat(),
                phase = (theta % (2.0 * PI)).toFloat()
            )
        }
    }
}

private class ProjectedDot(
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f,
    var radius: Float = 1f,
    var alpha: Float = 1f
)

@Composable
fun FibonacciOrb(
    state: OrbState,
    audioLevel: Float,
    pulseEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = LocalJarvisColors.current
    val currentState by rememberUpdatedState(state)
    val currentAudio by rememberUpdatedState(audioLevel.coerceIn(0f, 1f))
    val currentPulse by rememberUpdatedState(pulseEnabled)

    val points = remember { FibonacciSphere.points }
    val projected = remember { Array(FibonacciSphere.POINT_COUNT) { ProjectedDot() } }
    val sortIndices = remember { IntArray(FibonacciSphere.POINT_COUNT) { it } }

    // Animation state mutated smoothly on UI frame clock without extra allocations
    var frameTick by remember { mutableLongStateOf(0L) }
    val anim = remember {
        object {
            var rotY = 0f
            var rotX = 0.18f
            var elapsed = 0f
            var smoothAudio = 0f
            var smoothAlpha = 0.42f
            var smoothDotScale = 1f
            var smoothRadiusScale = 1f
            var smoothRotYSpeed = 0.18f
            var smoothSpread = 0f
        }
    }

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos == 0L) {
                    lastNanos = frameNanos
                    return@withFrameNanos
                }
                val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = frameNanos
                anim.elapsed += dt

                val targetAudio = if (currentPulse) currentAudio else 0f
                val audioLerp = 1f - exp(-14f * dt)
                anim.smoothAudio += (targetAudio - anim.smoothAudio) * audioLerp

                val targetAlpha: Float
                val targetDotScale: Float
                val targetRadiusScale: Float
                val targetRotYSpeed: Float
                val targetSpread: Float

                when (currentState) {
                    OrbState.STANDBY -> {
                        val breathe = if (currentPulse) {
                            1f + 0.025f * sin(anim.elapsed * 1.4f)
                        } else {
                            1f
                        }
                        targetAlpha = 0.42f
                        targetDotScale = 0.92f
                        targetRadiusScale = breathe
                        targetRotYSpeed = 0.18f
                        targetSpread = 0f
                    }
                    OrbState.LISTENING -> {
                        targetAlpha = 0.95f
                        targetDotScale = 1f + anim.smoothAudio * 0.22f
                        targetRadiusScale = 1f + anim.smoothAudio * 0.14f
                        targetRotYSpeed = 0.36f + anim.smoothAudio * 0.45f
                        targetSpread = anim.smoothAudio * 0.24f
                    }
                    OrbState.THINKING -> {
                        targetAlpha = 0.88f
                        targetDotScale = 0.72f
                        targetRadiusScale = 0.96f
                        targetRotYSpeed = 1.65f
                        targetSpread = 0f
                    }
                    OrbState.SPEAKING -> {
                        targetAlpha = 1f
                        targetDotScale = 1f + anim.smoothAudio * 0.62f
                        targetRadiusScale = 1f + anim.smoothAudio * 0.30f
                        targetRotYSpeed = 0.42f + anim.smoothAudio * 0.35f
                        targetSpread = anim.smoothAudio * 0.10f
                    }
                }

                val stateLerp = 1f - exp(-8f * dt)
                anim.smoothAlpha += (targetAlpha - anim.smoothAlpha) * stateLerp
                anim.smoothDotScale += (targetDotScale - anim.smoothDotScale) * stateLerp
                anim.smoothRadiusScale += (targetRadiusScale - anim.smoothRadiusScale) * stateLerp
                anim.smoothRotYSpeed += (targetRotYSpeed - anim.smoothRotYSpeed) * stateLerp
                anim.smoothSpread += (targetSpread - anim.smoothSpread) * stateLerp

                anim.rotY = (anim.rotY + anim.smoothRotYSpeed * dt) % (2f * PI.toFloat())
                anim.rotX = 0.20f + 0.12f * sin(anim.elapsed * 0.45f)

                frameTick = frameNanos
            }
        }
    }

    Canvas(modifier = modifier) {
        // Read frameTick so Canvas redraws once per frame
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTick

        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val baseRadius = size.minDimension * 0.33f * anim.smoothRadiusScale
        val baseDotRadius = (size.minDimension * 0.0082f).coerceAtLeast(1.4f) * anim.smoothDotScale

        val cosY = cos(anim.rotY)
        val sinY = sin(anim.rotY)
        val cosX = cos(anim.rotX)
        val sinX = sin(anim.rotX)
        val spread = anim.smoothSpread
        val elapsed = anim.elapsed

        for (i in 0 until FibonacciSphere.POINT_COUNT) {
            val p = points[i]
            val radialBoost = if (spread > 0.001f) {
                1f + spread * (0.55f + 0.45f * sin(elapsed * 7.5f + p.phase * 2f))
            } else {
                1f
            }

            val px3 = p.x * radialBoost
            val py3 = p.y * radialBoost
            val pz3 = p.z * radialBoost

            val x1 = px3 * cosY + pz3 * sinY
            val z1 = -px3 * sinY + pz3 * cosY

            val y2 = py3 * cosX - z1 * sinX
            val z2 = py3 * sinX + z1 * cosX

            val perspective = 2.8f / (2.8f - z2 * 0.6f)
            val depthNorm = ((z2 + 1f) * 0.5f).coerceIn(0f, 1f)

            val dot = projected[i]
            dot.x = cx + x1 * baseRadius * perspective
            dot.y = cy + y2 * baseRadius * perspective
            dot.z = z2
            dot.radius = (baseDotRadius * (0.55f + 0.75f * depthNorm) * perspective).coerceAtLeast(0.7f)
            dot.alpha = (anim.smoothAlpha * (0.22f + 0.78f * depthNorm)).coerceIn(0.05f, 1f)
            sortIndices[i] = i
        }

        // Insertion sort back-to-front on z (nearly ordered across frames, zero allocations)
        for (i in 1 until FibonacciSphere.POINT_COUNT) {
            val keyIdx = sortIndices[i]
            val keyZ = projected[keyIdx].z
            var j = i - 1
            while (j >= 0 && projected[sortIndices[j]].z > keyZ) {
                sortIndices[j + 1] = sortIndices[j]
                j--
            }
            sortIndices[j + 1] = keyIdx
        }

        val dotColor = colors.foreground
        for (i in 0 until FibonacciSphere.POINT_COUNT) {
            val dot = projected[sortIndices[i]]
            drawCircle(
                color = dotColor.copy(alpha = dot.alpha),
                radius = dot.radius,
                center = Offset(dot.x, dot.y)
            )
        }
    }
}
