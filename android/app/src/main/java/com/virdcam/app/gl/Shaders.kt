package com.virdcam.app.gl

/**
 * Shaders de los efectos. Son la versión en GPU de los efectos de escritorio (effects.py
 * y fondos.py): cada uno recibe la imagen anterior en uTex y la intensidad en uS (0..1).
 */
object Shaders {

    const val VERTICE = """#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
uniform mat4 uTexMatrix;
uniform mat2 uRot;
out vec2 vUv;
void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
    vec2 c = uRot * (aUv - 0.5) + 0.5;
    vUv = (uTexMatrix * vec4(c, 0.0, 1.0)).xy;
}
"""

    /** Cuadro de la cámara (textura externa) → textura normal. */
    const val ENTRADA = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
in vec2 vUv;
out vec4 fragColor;
uniform samplerExternalOES uTex;
void main() { fragColor = vec4(texture(uTex, vUv).rgb, 1.0); }
"""

    private const val CABECERA = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uTex;
uniform vec2 uTexel;
uniform float uS;
uniform float uTiempo;
float gris(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }
vec3 posterizar(vec3 c, float niveles) {
    float paso = floor(256.0 / niveles);
    return clamp((floor(c * 255.0 / paso) * paso + paso * 0.5) / 255.0, 0.0, 1.0);
}
"""

    private fun fragmento(cuerpo: String) = CABECERA + cuerpo

    val COPIAR = fragmento("""
void main() { fragColor = vec4(texture(uTex, vUv).rgb, 1.0); }
""")

    /** Desenfoque gaussiano separable de 9 muestras (5 lecturas con filtrado lineal). */
    val GAUSS = fragmento("""
uniform vec2 uDir;
void main() {
    vec3 c = texture(uTex, vUv).rgb * 0.2270270270;
    c += texture(uTex, vUv + uDir * 1.3846153846).rgb * 0.3162162162;
    c += texture(uTex, vUv - uDir * 1.3846153846).rgb * 0.3162162162;
    c += texture(uTex, vUv + uDir * 3.2307692308).rgb * 0.0702702703;
    c += texture(uTex, vUv - uDir * 3.2307692308).rgb * 0.0702702703;
    fragColor = vec4(c, 1.0);
}
""")

    /** Filtro bilateral 5x5 (suaviza sin borrar bordes). */
    val BILATERAL = fragmento("""
uniform float uPaso;
uniform float uSigmaColor;
uniform float uSigmaEsp;
void main() {
    vec3 c0 = texture(uTex, vUv).rgb;
    vec3 suma = vec3(0.0);
    float peso = 0.0;
    for (int y = -2; y <= 2; y++) {
        for (int x = -2; x <= 2; x++) {
            vec2 o = vec2(float(x), float(y));
            vec3 c = texture(uTex, vUv + o * uTexel * uPaso).rgb;
            vec3 d = abs(c - c0);
            float dl = d.r + d.g + d.b;
            float w = exp(-dot(o, o) / (2.0 * uSigmaEsp * uSigmaEsp) - dl * dl / (2.0 * uSigmaColor * uSigmaColor));
            suma += c * w;
            peso += w;
        }
    }
    fragColor = vec4(suma / peso, 1.0);
}
""")

    val ESPEJO = fragmento("""
void main() { fragColor = texture(uTex, vec2(1.0 - vUv.x, vUv.y)); }
""")

    /** Fondo borroso y fondo virtual: mezcla a la persona con uFondo según la máscara. */
    val FONDO = fragmento("""
uniform sampler2D uMascara;
uniform sampler2D uFondo;
uniform vec4 uFondoUv;
uniform vec2 uMascaraTexel;
uniform float uSuavidad;
void main() {
    vec3 persona = texture(uTex, vUv).rgb;
    vec3 fondo = texture(uFondo, vUv * uFondoUv.xy + uFondoUv.zw).rgb;
    // La máscara llega con las filas de arriba hacia abajo.
    vec2 muv = vec2(vUv.x, 1.0 - vUv.y);
    float radio = 0.5 + 2.0 * uSuavidad;
    float pendiente = 12.0 - 9.0 * uSuavidad;
    float m = 0.0;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            float v = texture(uMascara, muv + vec2(float(x), float(y)) * uMascaraTexel * radio).r;
            m += clamp((v - 0.5) * pendiente + 0.5, 0.0, 1.0);
        }
    }
    m /= 9.0;
    fragColor = vec4(mix(fondo, persona, m), 1.0);
}
""")

    /** Mezcla la versión suavizada (uSuave) con el original. */
    val BELLEZA = fragmento("""
uniform sampler2D uSuave;
void main() {
    vec3 o = texture(uTex, vUv).rgb;
    vec3 s = texture(uSuave, vUv).rgb;
    fragColor = vec4(mix(o, s, 0.25 + 0.75 * uS), 1.0);
}
""")

    val CALIDO = fragmento("""
void main() {
    vec3 c = texture(uTex, vUv).rgb;
    c += vec3(45.0, 10.0, -35.0) / 255.0 * uS;
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
""")

    val FRIO = fragmento("""
void main() {
    vec3 c = texture(uTex, vUv).rgb;
    c += vec3(-35.0, 0.0, 45.0) / 255.0 * uS;
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
""")

    val GRIS = fragmento("""
void main() {
    vec3 c = texture(uTex, vUv).rgb;
    fragColor = vec4(mix(c, vec3(gris(c)), uS), 1.0);
}
""")

    val SEPIA = fragmento("""
void main() {
    vec3 c = texture(uTex, vUv).rgb;
    vec3 s = vec3(
        dot(c, vec3(0.393, 0.769, 0.189)),
        dot(c, vec3(0.349, 0.686, 0.168)),
        dot(c, vec3(0.272, 0.534, 0.131)));
    fragColor = vec4(mix(c, clamp(s, 0.0, 1.0), uS), 1.0);
}
""")

    /** Mapa de color "jet", igual que COLORMAP_JET de OpenCV. */
    val TERMICA = fragmento("""
void main() {
    vec3 c = texture(uTex, vUv).rgb;
    float g = gris(c);
    vec3 jet = clamp(vec3(1.5 - abs(4.0 * g - 3.0), 1.5 - abs(4.0 * g - 2.0), 1.5 - abs(4.0 * g - 1.0)), 0.0, 1.0);
    fragColor = vec4(mix(c, jet, uS), 1.0);
}
""")

    val INVERTIDO = fragmento("""
void main() {
    vec3 c = texture(uTex, vUv).rgb;
    fragColor = vec4(mix(c, 1.0 - c, uS), 1.0);
}
""")

    /** Curva en forma de tienda: sube hasta el umbral y luego baja (efecto Sabattier). */
    val SOLARIZADO = fragmento("""
void main() {
    vec3 c = texture(uTex, vUv).rgb;
    float u = (230.0 - uS * 170.0) / 255.0;
    vec3 sube = c / u;
    vec3 baja = (1.0 - c) / (1.0 - u);
    fragColor = vec4(clamp(mix(sube, baja, step(u, c)), 0.0, 1.0), 1.0);
}
""")

    val POSTERIZADO = fragmento("""
void main() {
    vec3 c = texture(uTex, vUv).rgb;
    fragColor = vec4(posterizar(c, floor(2.0 + (1.0 - uS) * 6.0 + 0.5)), 1.0);
}
""")

    /** Colores planos (uPeq, ya suavizado a 1/3) y contornos con umbral adaptativo. */
    val CARICATURA = fragmento("""
uniform sampler2D uPeq;
void main() {
    vec3 col = posterizar(texture(uPeq, vUv).rgb, floor(4.0 + (1.0 - uS) * 8.0 + 0.5));
    float g0 = 0.0;
    g0 += gris(texture(uTex, vUv).rgb) * 0.4;
    g0 += gris(texture(uTex, vUv + vec2(uTexel.x, 0.0)).rgb) * 0.15;
    g0 += gris(texture(uTex, vUv - vec2(uTexel.x, 0.0)).rgb) * 0.15;
    g0 += gris(texture(uTex, vUv + vec2(0.0, uTexel.y)).rgb) * 0.15;
    g0 += gris(texture(uTex, vUv - vec2(0.0, uTexel.y)).rgb) * 0.15;
    float media = 0.0;
    for (int y = -2; y <= 2; y++) {
        for (int x = -2; x <= 2; x++) {
            media += gris(texture(uTex, vUv + vec2(float(x), float(y)) * uTexel * 2.0).rgb);
        }
    }
    media /= 25.0;
    float c = (2.0 + (1.0 - uS) * 6.0) / 255.0;
    float borde = smoothstep(-0.008, 0.008, g0 - (media - c));
    fragColor = vec4(col * borde, 1.0);
}
""")

    /** Gris invertido (primer paso del boceto). */
    val GRIS_INVERTIDO = fragmento("""
void main() { fragColor = vec4(vec3(1.0 - gris(texture(uTex, vUv).rgb)), 1.0); }
""")

    /** Sobreexposición de color: gris / (1 - gris invertido desenfocado). */
    val BOCETO = fragmento("""
uniform sampler2D uBorroso;
void main() {
    float g = gris(texture(uTex, vUv).rgb);
    float b = texture(uBorroso, vUv).r;
    float d = clamp(g * 256.0 / (255.0 * max(1.0 - b, 0.002)), 0.0, 1.0);
    fragColor = vec4(vec3(d), 1.0);
}
""")

    /** Bordes con Sobel (aproximación de Canny). */
    val BORDES = fragmento("""
float g(vec2 o) { return gris(texture(uTex, vUv + o * uTexel).rgb); }
void main() {
    float tl = g(vec2(-1.0, 1.0)), t = g(vec2(0.0, 1.0)), tr = g(vec2(1.0, 1.0));
    float l = g(vec2(-1.0, 0.0)), r = g(vec2(1.0, 0.0));
    float bl = g(vec2(-1.0, -1.0)), b = g(vec2(0.0, -1.0)), br = g(vec2(1.0, -1.0));
    float gx = (tr + 2.0 * r + br) - (tl + 2.0 * l + bl);
    float gy = (tl + 2.0 * t + tr) - (bl + 2.0 * b + br);
    float e = smoothstep(0.30, 0.50, abs(gx) + abs(gy));
    fragColor = vec4(vec3(e), 1.0);
}
""")

    val NEON = fragmento("""
uniform sampler2D uBordes;
uniform sampler2D uBrillo;
uniform vec3 uColor;
void main() {
    vec3 c = texture(uTex, vUv).rgb;
    float m = clamp(texture(uBordes, vUv).r + texture(uBrillo, vUv).r * 2.5, 0.0, 1.0);
    fragColor = vec4(clamp(c * 0.7 * (1.0 - uS) + uColor * m, 0.0, 1.0), 1.0);
}
""")

    val PIXELADO = fragmento("""
uniform float uBloque;
void main() {
    vec2 px = vUv / uTexel;
    vec2 centro = (floor(px / uBloque) + 0.5) * uBloque;
    fragColor = texture(uTex, centro * uTexel);
}
""")

    /** Canales separados y franjas horizontales desplazadas al azar. */
    val GLITCH = fragmento("""
uniform float uDesp;
uniform vec4 uBandas[10];
uniform int uNumBandas;
void main() {
    vec2 uv = vUv;
    for (int i = 0; i < 10; i++) {
        if (i >= uNumBandas) break;
        vec4 b = uBandas[i];
        if (uv.y >= b.x && uv.y < b.y) uv.x = fract(uv.x - b.z);
    }
    float d = uDesp * uTexel.x;
    float r = texture(uTex, vec2(fract(uv.x - d), uv.y)).r;
    float g = texture(uTex, uv).g;
    float bl = texture(uTex, vec2(fract(uv.x + d), uv.y)).b;
    fragColor = vec4(r, g, bl, 1.0);
}
""")

    val VHS = fragmento("""
uniform float uDesp;
uniform float uAlto;
uniform float uSemilla;
uniform float uPeriodo;
vec3 suave(vec2 uv) {
    vec3 c = texture(uTex, uv).rgb * 0.25;
    c += texture(uTex, uv + vec2(uTexel.x, 0.0)).rgb * 0.125;
    c += texture(uTex, uv - vec2(uTexel.x, 0.0)).rgb * 0.125;
    c += texture(uTex, uv + vec2(0.0, uTexel.y)).rgb * 0.125;
    c += texture(uTex, uv - vec2(0.0, uTexel.y)).rgb * 0.125;
    c += texture(uTex, uv + uTexel).rgb * 0.0625;
    c += texture(uTex, uv - uTexel).rgb * 0.0625;
    c += texture(uTex, uv + vec2(uTexel.x, -uTexel.y)).rgb * 0.0625;
    c += texture(uTex, uv + vec2(-uTexel.x, uTexel.y)).rgb * 0.0625;
    return c;
}
float azar(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
void main() {
    vec3 c = suave(vUv);
    c.r = suave(vUv - vec2(uDesp * uTexel.x, 0.0)).r;
    // líneas de escaneo
    if (mod(floor(gl_FragCoord.y / (uPeriodo * 0.5)), 2.0) < 1.0) c *= 1.0 - 0.35 * uS;
    // ruido
    c += azar(floor(gl_FragCoord.xy) + uSemilla) * (50.0 / 255.0) * (0.2 + 0.8 * uS);
    // banda de tracking que baja por la imagen
    float banda = max(4.0, floor(uAlto / 25.0));
    float y = mod(uTiempo * 90.0 * uAlto / 720.0, uAlto + banda) - banda;
    float py = uAlto - gl_FragCoord.y;
    if (py >= y && py < y + banda) c += 35.0 / 255.0;
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
""")

    val VINETA = fragmento("""
void main() {
    vec3 c = texture(uTex, vUv).rgb;
    vec2 d = vUv - 0.5;
    float m = pow(exp(-2.0 * dot(d, d)), 0.5 + 2.5 * uS);
    fragColor = vec4(c * m, 1.0);
}
""")
}
