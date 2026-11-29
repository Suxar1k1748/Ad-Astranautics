#version 150

in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float LayerScale;

out vec3 localPos;
out vec3 viewPos;
out vec3 camLocal;
out vec3 rayDirLocal;

void main() {
    float scale = LayerScale > 0.001 ? LayerScale : 1.0;
    vec3 scaledPos = Position * scale;
    localPos = scaledPos;

    vec4 eyePos = ModelViewMat * vec4(scaledPos, 1.0);
    viewPos = eyePos.xyz;

    // предполагаем что ModelViewMat ортогональна с равномерным масштабом, иначе invRot сломается
    mat3 mv3 = mat3(ModelViewMat);
    float mvScale = max(1e-6, length(mv3[0]));
    mat3 invRot = transpose(mv3 / mvScale);

    camLocal = -(invRot * ModelViewMat[3].xyz) / mvScale;
    rayDirLocal = invRot * eyePos.xyz;

    gl_Position = ProjMat * eyePos;
}
