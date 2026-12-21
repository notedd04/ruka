package com.example.ui.components

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.engine.NativeAppSceneSpec
import com.example.engine.NativeEntity3dSpec
import com.example.engine.NativeRuntimeKind
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Zero-WebView, Play-compliant native runtime renderer supporting Jetpack Compose M3 UI
 * and OpenGL ES 3.0 real-time 3D scene rendering via GLSurfaceView.
 */
@Composable
fun NativeAppRuntimeStage(
    spec: NativeAppSceneSpec,
    modifier: Modifier = Modifier
) {
    val sliderValues = remember(spec.id) { mutableStateMapOf<String, Float>() }
    val toggleValues = remember(spec.id) { mutableStateMapOf<String, Boolean>() }
    var statusBanner by remember(spec.id) { androidx.compose.runtime.mutableStateOf("") }
    var glesSpinMultiplier by remember(spec.id) { mutableFloatStateOf(1f) }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val stageHeight = if (maxWidth > 540.dp) 300.dp else 220.dp
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("native_runtime_stage"),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = spec.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (spec.subtitle.isNotBlank()) {
                    Text(
                        text = spec.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (spec.runtime == NativeRuntimeKind.OPENGLES_3D) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(stageHeight)
                            .testTag("native_gles3_surface"),
                        factory = { ctx ->
                            GLSurfaceView(ctx).apply {
                                setEGLContextClientVersion(3)
                                setRenderer(AioGles3Renderer(spec.entities3d) { glesSpinMultiplier })
                                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                            }
                        }
                    )
                }

                spec.controls.forEach { ctrl ->
                    when (ctrl.kind.lowercase()) {
                        "button" -> Button(
                            onClick = { statusBanner = "Triggered ${ctrl.label}" },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("native_ctrl_${ctrl.id}")
                        ) {
                            Text(ctrl.label)
                        }
                        "slider" -> {
                            val current = sliderValues[ctrl.id]
                                ?: ctrl.value.toFloatOrNull()
                                ?: ((ctrl.min + ctrl.max) / 2f)
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "${ctrl.label}: ${String.format("%.1f", current)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Slider(
                                    value = current.coerceIn(ctrl.min, ctrl.max),
                                    onValueChange = {
                                        sliderValues[ctrl.id] = it
                                        if (ctrl.label.contains("spin", true) || ctrl.label.contains("speed", true)) {
                                            glesSpinMultiplier = (it / 20f).coerceIn(0f, 5f)
                                        }
                                    },
                                    valueRange = ctrl.min..maxOf(ctrl.max, ctrl.min + 1f),
                                    modifier = Modifier.testTag("native_ctrl_${ctrl.id}")
                                )
                            }
                        }
                        "toggle" -> {
                            val checked = toggleValues[ctrl.id] ?: ctrl.value.equals("true", true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = ctrl.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Switch(
                                    checked = checked,
                                    onCheckedChange = { toggleValues[ctrl.id] = it },
                                    modifier = Modifier.testTag("native_ctrl_${ctrl.id}")
                                )
                            }
                        }
                        else -> Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = ctrl.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (ctrl.value.isNotBlank()) {
                                    Text(
                                        text = ctrl.value,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                if (statusBanner.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = statusBanner,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

private class AioGles3Renderer(
    private val entities: List<NativeEntity3dSpec>,
    private val speedProvider: () -> Float
) : GLSurfaceView.Renderer {
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val tempMatrix = FloatArray(16)
    private var program = 0
    private var angle = 0f
    private lateinit var cubeBuffer: FloatBuffer

    private val cubeCoords = floatArrayOf(
        // Front face
        -0.5f, -0.5f, 0.5f,  0.5f, -0.5f, 0.5f,  0.5f, 0.5f, 0.5f,
        -0.5f, -0.5f, 0.5f,  0.5f, 0.5f, 0.5f,  -0.5f, 0.5f, 0.5f,
        // Back face
        -0.5f, -0.5f, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f, -0.5f,
        -0.5f, -0.5f, -0.5f,  0.5f, 0.5f, -0.5f, 0.5f, -0.5f, -0.5f,
        // Left face
        -0.5f, -0.5f, -0.5f, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f,
        -0.5f, -0.5f, -0.5f, -0.5f, 0.5f, 0.5f,  -0.5f, 0.5f, -0.5f,
        // Right face
        0.5f, -0.5f, -0.5f,  0.5f, 0.5f, -0.5f,  0.5f, 0.5f, 0.5f,
        0.5f, -0.5f, -0.5f,  0.5f, 0.5f, 0.5f,   0.5f, -0.5f, 0.5f,
        // Top face
        -0.5f, 0.5f, -0.5f, -0.5f, 0.5f, 0.5f,  0.5f, 0.5f, 0.5f,
        -0.5f, 0.5f, -0.5f,  0.5f, 0.5f, 0.5f,  0.5f, 0.5f, -0.5f,
        // Bottom face
        -0.5f, -0.5f, -0.5f,  0.5f, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f,
        -0.5f, -0.5f, -0.5f,  0.5f, -0.5f, 0.5f,  -0.5f, -0.5f, 0.5f
    )

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.05f, 0.07f, 0.11f, 1.0f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        cubeBuffer = ByteBuffer.allocateDirect(cubeCoords.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(cubeCoords)
        cubeBuffer.position(0)

        val vsCode = """
            #version 300 es
            uniform mat4 uMVPMatrix;
            in vec4 vPosition;
            void main() {
                gl_Position = uMVPMatrix * vPosition;
            }
        """.trimIndent()
        val fsCode = """
            #version 300 es
            precision mediump float;
            uniform vec4 vColor;
            out vec4 fragColor;
            void main() {
                fragColor = vColor;
            }
        """.trimIndent()
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vsCode)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fsCode)
        program = GLES30.glCreateProgram().also {
            GLES30.glAttachShader(it, vs)
            GLES30.glAttachShader(it, fs)
            GLES30.glLinkProgram(it)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        val ratio = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.frustumM(projMatrix, 0, -ratio, ratio, -1f, 1f, 2f, 20f)
        Matrix.setLookAtM(viewMatrix, 0, 0f, 1.2f, 4.5f, 0f, 0f, 0f, 0f, 1f, 0f)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glUseProgram(program)
        val posHandle = GLES30.glGetAttribLocation(program, "vPosition")
        val colorHandle = GLES30.glGetUniformLocation(program, "vColor")
        val mvpHandle = GLES30.glGetUniformLocation(program, "uMVPMatrix")

        GLES30.glEnableVertexAttribArray(posHandle)
        GLES30.glVertexAttribPointer(posHandle, 3, GLES30.GL_FLOAT, false, 12, cubeBuffer)

        angle += 0.8f * speedProvider()
        val renderList = entities.ifEmpty { listOf(NativeEntity3dSpec("default_cube")) }
        renderList.forEach { ent ->
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, ent.x, ent.y, ent.z)
            Matrix.rotateM(modelMatrix, 0, angle * ent.spinSpeed, 0.3f, 1f, 0.2f)
            Matrix.scaleM(modelMatrix, 0, ent.scale, ent.scale, ent.scale)
            Matrix.multiplyMM(tempMatrix, 0, viewMatrix, 0, modelMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, tempMatrix, 0)

            val r = ((ent.colorHex shr 16) and 0xFF) / 255f
            val g = ((ent.colorHex shr 8) and 0xFF) / 255f
            val b = (ent.colorHex and 0xFF) / 255f
            GLES30.glUniform4f(colorHandle, r, g, b, 1f)
            GLES30.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 36)
        }
        GLES30.glDisableVertexAttribArray(posHandle)
    }

    private fun compileShader(type: Int, code: String): Int =
        GLES30.glCreateShader(type).also { shader ->
            GLES30.glShaderSource(shader, code)
            GLES30.glCompileShader(shader)
        }
}
