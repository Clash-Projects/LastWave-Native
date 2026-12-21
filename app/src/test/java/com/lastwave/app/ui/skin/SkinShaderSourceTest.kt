package com.lastwave.app.ui.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class SkinShaderSourceTest {

    private val plasma = """
        // how fast
        uniform float2 resolution;
        uniform float time, speed;
        layout(color) uniform half4 accent;
        uniform int steps;
        uniform float3x3 turn;
        uniform float levels[4];
        float tanh(float x) { return x / (1 + abs(x)); }
        half4 main(float2 p) {
            half2 uv = p / resolution;
            float v = 0;
            for (int i = 0; i < 3; i++) { v += sin(uv.x * 10 + float(i)); }
            return half4(accent.rgb * saturate(tanh(v) * speed), 1);
        }
    """.trimIndent()

    @Test
    fun readsWhatAShaderDeclares() {
        val source = SkinShaderSource(plasma)
        assertThat(source.filters).isFalse()
        assertThat(source.uniforms).containsExactly(
            "resolution", SkinUniform(2),
            "time", SkinUniform(1),
            "speed", SkinUniform(1),
            "accent", SkinUniform(4, isColor = true),
            "steps", SkinUniform(1, isInt = true),
        )
        assertThat(SkinShaderSource("// uniform shader content;\n uniform float x;").filters).isFalse()
        assertThat(SkinShaderSource("uniform shader content; half4 main(float2 p) { return content.eval(p); }").filters).isTrue()
    }

    @Test
    fun translatesTypesMainAndCoordinates() {
        val glsl = SkinShaderSource(plasma).toGlsl()
        assertThat(glsl).startsWith("#version 300 es\n")
        assertThat(glsl).contains("uniform vec2 resolution;")
        assertThat(glsl).contains("\n uniform vec4 accent;")
        assertThat(glsl).contains("uniform mat3 turn;")
        assertThat(glsl).contains("vec4 skin_main(vec2 p) {")
        assertThat(glsl).contains("vec2 uv = p / resolution;")
        assertThat(glsl).contains("vec3 saturate(vec3 x)")
        assertThat(glsl).contains("skin_main(vec2(gl_FragCoord.x, skin_view.z - gl_FragCoord.y) * skin_view.xy)")
        assertThat(glsl).doesNotContainMatch("\\b(half|float)[234]\\b|layout|//")
        // The skin's own tanh would redefine a GLSL ES function.
        assertThat(glsl).contains("float tanh_(float x)")
        assertThat(glsl).contains("tanh_(v)")
    }

    @Test
    fun keepsTheLinesOfTheFile() {
        val glsl = SkinShaderSource("/* a\nb */\nhalf4 main(float2 p) {\n  return half4(p, 0, 1);\n}").toGlsl()
        val body = glsl.substringAfter("#line 1\n").lines()
        assertThat(body[2]).startsWith("vec4 skin_main")
        assertThat(body[3]).isEqualTo("  return vec4(p, 0.0, 1.0);")
    }

    @Test
    fun onlyFloatLiteralsGainAPoint() {
        val glsl = SkinShaderSource(plasma).toGlsl()
        assertThat(glsl).contains("return x / (1.0 + abs(x));")
        assertThat(glsl).contains("float v = 0.0;")
        assertThat(glsl).contains("for (int i = 0; i < 3; i++)")
        assertThat(glsl).contains("sin(uv.x * 10.0 + float(i))")
        assertThat(glsl).contains("uniform float levels[4];")

        val ints = SkinShaderSource(
            """
            const int A = 1, B = 2;
            float pick(float x, int n) { return x * 2; }
            int twice(int n) { return 2; }
            half4 main(float2 p) {
                float a[2];
                a[0] = 3 + 1e3;
                float c = pick(p.x, 4);
                if (B > 1) a[1] = pow(c, 2);
                return half4(a[1] * 5);
            }
            """.trimIndent(),
        ).toGlsl()
        assertThat(ints).contains("const int A = 1, B = 2;")
        assertThat(ints).contains("a[0] = 3.0 + 1e3;")
        assertThat(ints).contains("pick(p.x, 4)")
        assertThat(ints).contains("return 2;")
    }

    @Test
    fun refusesWhatItCannotCarryOver() {
        fun reason(agsl: String) = assertThrows(IllegalArgumentException::class.java) { SkinShaderSource(agsl).toGlsl() }.message
        assertThat(reason("uniform shader content; half4 main(float2 p) { return content.eval(p); }")).contains("content")
        assertThat(reason("uniform shader other; half4 main(float2 p) { return other.eval(p); }")).contains("content")
        assertThat(reason("half4 main(float2 p, half4 c) { return c; }")).contains("main")
        assertThat(reason("#define X 1\nhalf4 main(float2 p) { return half4(1); }")).contains("#")
        assertThat(reason("half4 main(float2 p) { return half4(toLinearSrgb(half3(1)), 1); }")).contains("toLinearSrgb")
        assertThat(reason("layout(binding = 1) uniform float x; half4 main(float2 p) { return half4(x); }")).contains("layout")
        assertThat(reason((0..32).joinToString("") { "uniform float u$it;" })).contains("uniforms")
        assertThat(reason("uniform")).contains("main")
    }
}
