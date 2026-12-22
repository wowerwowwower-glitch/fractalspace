#version 150 core

in vec3 Position;
in vec3 Color;

uniform vec3 uCameraOrigin;
uniform vec3 uCameraRight;
uniform vec3 uCameraUp;
uniform vec3 uCameraForward;
uniform float uAspect;
uniform float uTanHalfFov;
uniform float uNear;
uniform float uFar;

out vec3 vColor;
out vec3 vWorldPosition;
out float vDistance;

void main() {
    vec3 relative = Position - uCameraOrigin;
    float forwardDistance = dot(relative, uCameraForward);
    float rightDistance = dot(relative, uCameraRight);
    float upDistance = dot(relative, uCameraUp);
    vColor = Color;
    vWorldPosition = Position;
    vDistance = length(relative);

    if (forwardDistance <= uNear) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }

    float ndcX = rightDistance / (forwardDistance * uAspect * uTanHalfFov);
    float ndcY = upDistance / (forwardDistance * uTanHalfFov);
    float depth = uFar / (uFar - uNear)
            - (uFar * uNear) / ((uFar - uNear) * forwardDistance);
    gl_Position = vec4(ndcX, ndcY, depth * 2.0 - 1.0, 1.0);
}
