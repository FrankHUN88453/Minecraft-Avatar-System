#version 150

uniform sampler2D Sampler0;
uniform float FogStart;
uniform float FogEnd;

in vec2 texCoord0;
in vec3 light;
in vec3 viewNormal;
in float vertexDistance;

out vec4 fragColor;

// bright sky, dark horizon, dim ground and one highlight; same formula as LookBaker.chrome
float chrome(vec2 n) {
    float c = n.y > 0.04 ? 0.34 + 0.38 * clamp(n.y, 0.0, 1.0) : 0.08 + 0.16 * clamp(-n.y, 0.0, 1.0);
    c *= 1.0 - 0.6 * exp(-abs(n.y - 0.04) * 16.0);
    float h = pow(clamp(-0.6 * n.x + 0.8 * n.y, 0.0, 1.0), 12.0);
    return max(0.0, c + h * 0.85 - 0.42) * 1.3;
}

void main() {
    vec3 s = texture(Sampler0, texCoord0).rgb;
    if (s.r + s.g + s.b < 0.01) discard;
    float fog = 1.0 - smoothstep(FogStart, FogEnd, vertexDistance);
    fragColor = vec4(s * s * 2.0 * chrome(normalize(viewNormal).xy) * light * fog, 1.0);
}
