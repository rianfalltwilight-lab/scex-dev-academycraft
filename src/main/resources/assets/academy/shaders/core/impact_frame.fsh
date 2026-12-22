#version 150

// 冲击定格：把整个画面变成黑白漫画的一格。标成 InkColor 的像素涂黑，其余按明暗分成几档纸色，轮廓描线。

uniform sampler2D Sampler0;
uniform vec3 InkColor;

in vec2 uv;

out vec4 fragColor;

const vec3 INK = vec3(0.05, 0.07, 0.05);
// 夜里整个画面都是纸色，太白会刺眼。
const vec3 PAPER = vec3(0.80, 0.83, 0.79);
const vec3 SHADE = vec3(0.42, 0.47, 0.42);

float luma(vec2 at) {
    return dot(texture(Sampler0, at).rgb, vec3(0.299, 0.587, 0.114));
}

void main() {
    vec3 color = texture(Sampler0, uv).rgb;
    float here = dot(color, vec3(0.299, 0.587, 0.114));
    // 线的粗细按屏幕高度算，分辨率高也不会变细。
    vec2 size = vec2(textureSize(Sampler0, 0));
    vec2 texel = max(1.0, size.y / 720.0) / size;
    float edge = abs(here - luma(uv + vec2(texel.x, 0.0))) + abs(here - luma(uv + vec2(0.0, texel.y)))
            + abs(here - luma(uv - vec2(texel.x, 0.0))) + abs(here - luma(uv - vec2(0.0, texel.y)));
    // 夜里明暗差很小，按本身的亮度放大。
    float line = smoothstep(0.35, 0.9, edge / (here + 0.06));
    float shade = floor(clamp(here * 1.3, 0.0, 1.0) * 3.0 + 0.5) / 3.0;
    float ink = 1.0 - smoothstep(0.02, 0.10, distance(color, InkColor));
    fragColor = vec4(mix(mix(PAPER, SHADE, shade), INK, max(ink, line)), 1.0);
}
