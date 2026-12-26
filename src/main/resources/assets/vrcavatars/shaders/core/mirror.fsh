#version 150

uniform sampler2D Sampler0;
uniform vec2 ScreenSize;

in vec2 place;
// blocks to the lower, upper, left and right rim
in vec4 rim;

out vec4 fragColor;

// glass is never perfectly flat: slow, shallow waves bend the picture by a few pixels at most
vec2 uneven(vec2 p) {
    // whole numbers of waves per 256 blocks
    vec2 q = p * (6.2831853 / 256.0);
    return vec2(sin(q.x * 71.0 + q.y * 37.0) + 0.6 * sin(q.y * 113.0 - q.x * 29.0 + 1.7) + 0.35 * sin(q.x * 191.0 + q.y * 83.0 + 4.1),
                sin(q.y * 79.0 - q.x * 43.0 + 2.3) + 0.6 * sin(q.x * 127.0 + q.y * 31.0 + 0.6) + 0.35 * sin(q.y * 181.0 - q.x * 97.0 + 5.2)) / 1.95;
}

void main() {
    // the picture was rendered with the same projection, so every pixel shows what lies behind it
    vec2 bend = uneven(place) * 0.0032 * vec2(ScreenSize.y / ScreenSize.x, 1.0);
    bend *= smoothstep(0.0, 0.3, min(min(rim.x, rim.y), min(rim.z, rim.w)));
    vec2 at = clamp(gl_FragCoord.xy / ScreenSize + bend, vec2(0.001), vec2(0.999));
    vec3 c = texture(Sampler0, at).rgb;
    fragColor = vec4(c * vec3(0.93, 0.96, 0.97) + 0.015, 1.0);
}
