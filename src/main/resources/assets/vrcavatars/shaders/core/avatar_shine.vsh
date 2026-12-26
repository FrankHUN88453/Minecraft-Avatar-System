#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform sampler2D Sampler2;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 texCoord0;
out vec3 light;
out vec3 viewNormal;
out float vertexDistance;

void main() {
    vec4 p = ModelViewMat * vec4(Position, 1.0);
    // must match the vertex shader of the passes below exactly, or the depth test would flicker
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexDistance = length(p.xyz);
    texCoord0 = UV0;
    light = texelFetch(Sampler2, UV2 / 16, 0).rgb;
    viewNormal = mat3(ModelViewMat) * Normal;
    // menus draw with Y pointing down
    viewNormal.y *= sign(ProjMat[1][1]);
}
