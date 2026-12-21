# Fractal Space 0.6 — render pass notes

## Pipeline

1. `FractalSpaceClient` registers key mappings and initializes `FractalWorldRenderer`.
2. `FractalWorldRenderer` listens to `WorldRenderEvents.END_MAIN`.
3. On first active frame it loads `fractalspace_world.vsh/.fsh` using the active Minecraft resource manager.
4. GLSL is compiled and linked through OpenGL. A fullscreen VAO is created.
5. A color-only RGBA8 FBO is allocated at the selected resolution scale.
6. The current Minecraft camera position/orientation is transformed into the captured entry basis.
7. Uniforms are uploaded and one fullscreen triangle runs the Mandelbulb raymarch.
8. The off-screen image is linearly blitted onto the main draw framebuffer.
9. GL state touched by this pass is restored.

## Coordinate conventions

- Entry-camera forward is local `+Z` because the stored forward basis is the camera's world-space view direction.
- The full-object camera begins at local `(0, 0, -2.5)` and looks along local `+Z`.
- Boundary Zoom composes the current local Minecraft camera offset with the `ZoomChart` right/up/forward basis and a reversible chart scale.
- The chart mode is a camera-space map only. It does not yet move the server-side player in the mathematical fractal coordinate system.

## Deliberate limitations

- Color-only FBO: no depth attachment and no `gl_FragDepth` write.
- The pass is opaque and covers the main world color. The Minecraft world is intentionally not composited in this milestone.
- The Mandelbulb Distance Estimator is approximate and unsigned, not an exact signed distance field. The shader uses conservative stepping and refines the transition into the bounded set. The normal is estimated from a smooth escape-time potential, not from pretending DE is an SDF.
- Deep boundary view uses a limited float chart. 0.5's CPU double-double perturbation/reference atlas is not uploaded to this shader yet.
- The game client/Fabric build must still be verified on a machine with Gradle 9.2+ and actual Minecraft 1.21.11 runtime.

## Key mappings

`V` toggle; `]` zoom in; `[` zoom out; `B` toggle boundary chart; `R` recenter; `K` cycle resolution/quality.


## Build toolchain

Для Loom 1.14.10 требуется Gradle 9.2.1 или новее. Используется plugin id `net.fabricmc.fabric-loom-remap`, поскольку Minecraft 1.21.11 относится к последней обфусцированной ветке; Fabric docs указывают этот plugin id для 1.21.11 и старше.
