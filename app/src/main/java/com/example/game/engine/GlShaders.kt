package com.example.game.engine

import android.opengl.GLES20
import android.util.Log

/**
 * GLSL ES 2.0-compatible shaders (works across all Android emulators and GLES 3.0 GPUs)
 * providing Blinn-Phong sunlight, hemisphere ambient bounce, atmospheric exponential fog,
 * vehicle headlight spot illumination, dynamic sky dome with sun/moon/stars, animated water,
 * and alpha-blended particles/beacon beams.
 */
object GlShaders {

    const val WORLD_VERT = """
        uniform mat4 uMVP;
        uniform mat4 uModel;
        uniform vec3 uColorTint;
        uniform float uEmissive;

        attribute vec3 aPos;
        attribute vec3 aNormal;
        attribute vec3 aColor;

        varying vec3 vWorldPos;
        varying vec3 vNormal;
        varying vec3 vColor;
        varying float vEmissive;

        void main() {
            vec4 wp = uModel * vec4(aPos, 1.0);
            vWorldPos = wp.xyz;
            vNormal = normalize(mat3(uModel[0].xyz, uModel[1].xyz, uModel[2].xyz) * aNormal);
            vColor = aColor * uColorTint;
            vEmissive = uEmissive;
            gl_Position = uMVP * vec4(aPos, 1.0);
        }
    """

    const val WORLD_FRAG = """
        precision mediump float;

        uniform vec3 uCamPos;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform vec3 uSkyAmbient;
        uniform vec3 uGroundAmbient;
        uniform vec3 uFogColor;
        uniform float uFogDensity;
        uniform vec3 uHeadlightPos;
        uniform vec3 uHeadlightDir;
        uniform float uHeadlightStrength;

        varying vec3 vWorldPos;
        varying vec3 vNormal;
        varying vec3 vColor;
        varying float vEmissive;

        void main() {
            vec3 n = normalize(vNormal);
            vec3 v = normalize(uCamPos - vWorldPos);
            float ndl = max(dot(n, normalize(uSunDir)), 0.0);

            // Hemisphere sky/ground bounce for rich outdoor shading
            float hemi = n.y * 0.5 + 0.5;
            vec3 ambient = mix(uGroundAmbient, uSkyAmbient, hemi);

            // Specular Blinn-Phong glint
            vec3 h = normalize(normalize(uSunDir) + v);
            float spec = pow(max(dot(n, h), 0.0), 24.0) * 0.22 * ndl;

            // Optional dynamic vehicle/aircraft headlight cone
            vec3 lightAdd = vec3(0.0);
            if (uHeadlightStrength > 0.01) {
                vec3 toFrag = vWorldPos - uHeadlightPos;
                float dist = length(toFrag);
                if (dist < 75.0 && dist > 0.5) {
                    vec3 ld = toFrag / dist;
                    float spot = smoothstep(0.68, 0.94, dot(ld, normalize(uHeadlightDir)));
                    float att = (1.0 - dist / 75.0);
                    float diff = max(dot(n, -ld), 0.2);
                    lightAdd = vec3(1.0, 0.93, 0.72) * spot * att * att * diff * uHeadlightStrength * 1.4;
                }
            }

            vec3 lit = vColor * (ambient + uSunColor * ndl * 0.95 + lightAdd) + uSunColor * spec;
            vec3 base = mix(lit, vColor * 1.25, vEmissive);

            float distCam = length(vWorldPos - uCamPos);
            float fog = 1.0 - exp(-pow(distCam * uFogDensity, 1.45));
            fog = clamp(fog, 0.0, 1.0);
            vec3 col = mix(base, uFogColor, fog);

            gl_FragColor = vec4(col, 1.0);
        }
    """

    const val SKY_VERT = """
        uniform mat4 uVPNoTrans;
        attribute vec3 aPos;
        varying vec3 vDir;
        void main() {
            vDir = normalize(aPos);
            vec4 p = uVPNoTrans * vec4(aPos, 1.0);
            gl_Position = p.xyww;
        }
    """

    const val SKY_FRAG = """
        precision mediump float;
        uniform vec3 uZenithColor;
        uniform vec3 uHorizonColor;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform float uNightFactor;
        varying vec3 vDir;

        float hashStar(vec2 p) {
            return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
        }

        void main() {
            vec3 d = normalize(vDir);
            float elev = clamp(d.y, 0.0, 1.0);
            vec3 sky = mix(uHorizonColor, uZenithColor, pow(elev, 0.52));

            // Below horizon subtle atmospheric ground haze
            if (d.y < 0.0) {
                sky = mix(uHorizonColor, uHorizonColor * 0.65, clamp(-d.y * 3.0, 0.0, 1.0));
            }

            // Sun disc & warm halo
            float sunDot = dot(d, normalize(uSunDir));
            float halo = pow(max(sunDot, 0.0), 10.0) * 0.45;
            float disc = smoothstep(0.9965, 0.9990, sunDot);
            sky += uSunColor * (halo + disc * 1.6);

            // Crisp moon opposite the sun
            float moonDot = dot(d, -normalize(uSunDir));
            float moonDisc = smoothstep(0.9975, 0.9988, moonDot) * uNightFactor;
            sky += vec3(0.84, 0.90, 1.0) * moonDisc;

            // Subtle starry sky at night
            if (uNightFactor > 0.15 && d.y > 0.06) {
                vec2 cell = floor(d.xz / max(d.y, 0.08) * 140.0);
                float star = step(0.9968, hashStar(cell)) * uNightFactor * elev;
                sky += vec3(0.9, 0.95, 1.0) * star * 0.85;
            }

            gl_FragColor = vec4(sky, 1.0);
        }
    """

    const val WATER_VERT = """
        uniform mat4 uMVP;
        uniform mat4 uModel;
        attribute vec3 aPos;
        varying vec3 vWorldPos;
        void main() {
            vec4 wp = uModel * vec4(aPos, 1.0);
            vWorldPos = wp.xyz;
            gl_Position = uMVP * vec4(aPos, 1.0);
        }
    """

    const val WATER_FRAG = """
        precision mediump float;
        uniform vec3 uCamPos;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform vec3 uFogColor;
        uniform float uFogDensity;
        uniform float uTime;
        uniform vec2 uOriginOffset;
        varying vec3 vWorldPos;

        void main() {
            vec2 wp = vWorldPos.xz + uOriginOffset;
            float w1 = sin(wp.x * 0.18 + uTime * 1.6) * cos(wp.y * 0.14 - uTime * 1.2);
            float w2 = sin((wp.x + wp.y) * 0.31 - uTime * 2.1);
            vec3 n = normalize(vec3((w1 + w2) * 0.08, 1.0, (w1 - w2) * 0.08));

            vec3 v = normalize(uCamPos - vWorldPos);
            float fresnel = pow(1.0 - max(dot(n, v), 0.0), 3.0);

            vec3 deepCol = vec3(0.03, 0.23, 0.42);
            vec3 shallowCol = vec3(0.09, 0.56, 0.72);
            vec3 base = mix(shallowCol, deepCol, fresnel * 0.85 + 0.15);

            vec3 h = normalize(normalize(uSunDir) + v);
            float spec = pow(max(dot(n, h), 0.0), 64.0) * 1.1;
            vec3 col = base + uSunColor * spec + uFogColor * fresnel * 0.35;

            float dist = length(vWorldPos - uCamPos);
            float fog = clamp(1.0 - exp(-pow(dist * uFogDensity, 1.4)), 0.0, 1.0);
            col = mix(col, uFogColor, fog);

            gl_FragColor = vec4(col, 0.82);
        }
    """

    const val PARTICLE_VERT = """
        uniform mat4 uMVP;
        uniform float uPointScale;
        attribute vec3 aPos;
        attribute vec4 aColor;
        attribute float aSize;
        varying vec4 vColor;
        void main() {
            vColor = aColor;
            vec4 clip = uMVP * vec4(aPos, 1.0);
            gl_Position = clip;
            gl_PointSize = clamp(aSize * uPointScale / max(clip.w, 1.0), 2.0, 64.0);
        }
    """

    const val PARTICLE_FRAG = """
        precision mediump float;
        varying vec4 vColor;
        void main() {
            vec2 c = gl_PointCoord - vec2(0.5);
            float r = length(c);
            if (r > 0.5) discard;
            float alpha = (1.0 - r * 2.0) * vColor.a;
            gl_FragColor = vec4(vColor.rgb, alpha);
        }
    """

    fun compileProgram(vertSrc: String, fragSrc: String, tag: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertSrc, "$tag.vert")
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc, "$tag.frag")
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("GlShaders", "Program link failed ($tag): ${GLES20.glGetProgramInfoLog(prog)}")
        }
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        return prog
    }

    private fun compileShader(type: Int, src: String, tag: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("GlShaders", "Shader compile failed ($tag): ${GLES20.glGetShaderInfoLog(shader)}")
        }
        return shader
    }
}
