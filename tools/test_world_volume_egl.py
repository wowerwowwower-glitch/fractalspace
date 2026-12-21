#!/usr/bin/env python3
"""Compile, render and depth-test the actual world-volume shader using Mesa EGL."""
from __future__ import annotations

import ctypes as C
import ctypes.util
import math
import os
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources/assets/fractalspace/shaders/core"
VERT = (RES / "fractalspace_world.vsh").read_text(encoding="utf-8")
FRAG = (RES / "fractalspace_volume.fsh").read_text(encoding="utf-8")
W = int(os.environ.get("FRAC_TEST_WIDTH", "384"))
H = int(os.environ.get("FRAC_TEST_HEIGHT", "256"))
if not (64 <= W <= 2048 and 64 <= H <= 2048):
    raise SystemExit("FRAC_TEST_WIDTH/HEIGHT must be between 64 and 2048")

EGL = C.CDLL(ctypes.util.find_library("EGL"))

def proto(lib, name, restype, *args):
    f = getattr(lib, name)
    f.restype = restype
    f.argtypes = args
    return f

ptr = C.c_void_p
int_t = C.c_int
get_proc = proto(EGL, "eglGetProcAddress", ptr, C.c_char_p)
get_display_ext = C.CFUNCTYPE(ptr, ptr, ptr, ptr)(get_proc(b"eglGetPlatformDisplayEXT"))
if not get_display_ext:
    raise SystemExit("EGL surfaceless platform unavailable")
dpy = get_display_ext(ptr(0x31DD), None, None)
if not dpy:
    raise SystemExit("eglGetPlatformDisplayEXT failed")
initialize = proto(EGL, "eglInitialize", C.c_uint, ptr, C.POINTER(int_t), C.POINTER(int_t))
major, minor = int_t(), int_t()
if not initialize(dpy, C.byref(major), C.byref(minor)):
    raise SystemExit("eglInitialize failed")
bind_api = proto(EGL, "eglBindAPI", C.c_uint, C.c_uint)
if not bind_api(0x30A2):
    raise SystemExit("eglBindAPI(OpenGL) failed")
choose = proto(EGL, "eglChooseConfig", C.c_uint, ptr, C.POINTER(int_t), C.POINTER(ptr), int_t, C.POINTER(int_t))
attrs = (int_t * 15)(
    0x3033, 0x0001,       # EGL_SURFACE_TYPE, EGL_PBUFFER_BIT
    0x3040, 0x0008,       # EGL_RENDERABLE_TYPE, EGL_OPENGL_BIT
    0x3024, 8, 0x3023, 8, 0x3022, 8, 0x3021, 8,
    0x3025, 24,           # EGL_DEPTH_SIZE
    0x3038
)
config, count = ptr(), int_t()
if not choose(dpy, attrs, C.byref(config), 1, C.byref(count)) or count.value < 1:
    raise SystemExit("No EGL pbuffer config with depth buffer")
create_surface = proto(EGL, "eglCreatePbufferSurface", ptr, ptr, ptr, C.POINTER(int_t))
surf_attrs = (int_t * 5)(0x3057, W, 0x3056, H, 0x3038)
surf = create_surface(dpy, config, surf_attrs)
create_context = proto(EGL, "eglCreateContext", ptr, ptr, ptr, ptr, C.POINTER(int_t))
ctx_attrs = (int_t * 7)(0x3098, 3, 0x30FB, 2, 0x30FD, 1, 0x3038)
ctx = create_context(dpy, config, None, ctx_attrs)
if not ctx:
    raise SystemExit("eglCreateContext 3.2 failed")
make_current = proto(EGL, "eglMakeCurrent", C.c_uint, ptr, ptr, ptr, ptr)
if not make_current(dpy, surf, surf, ctx):
    raise SystemExit("eglMakeCurrent failed")

GL = C.CDLL(ctypes.util.find_library("GL"))
proc_gl = lambda name, restype, *args: C.CFUNCTYPE(restype, *args)(get_proc(name.encode()))
GLenum=C.c_uint; GLuint=C.c_uint; GLint=C.c_int; GLsizei=C.c_int; GLfloat=C.c_float
create_shader=proc_gl("glCreateShader",GLuint,GLenum)
shader_source=proc_gl("glShaderSource",None,GLuint,GLsizei,C.POINTER(C.c_char_p),C.POINTER(GLint))
compile_shader=proc_gl("glCompileShader",None,GLuint)
get_shader_iv=proc_gl("glGetShaderiv",None,GLuint,GLenum,C.POINTER(GLint))
get_shader_log=proc_gl("glGetShaderInfoLog",None,GLuint,GLsizei,C.POINTER(GLsizei),C.c_void_p)
create_program=proc_gl("glCreateProgram",GLuint)
attach=proc_gl("glAttachShader",None,GLuint,GLuint)
link=proc_gl("glLinkProgram",None,GLuint)
get_program_iv=proc_gl("glGetProgramiv",None,GLuint,GLenum,C.POINTER(GLint))
get_program_log=proc_gl("glGetProgramInfoLog",None,GLuint,GLsizei,C.POINTER(GLsizei),C.c_void_p)
use=proc_gl("glUseProgram",None,GLuint)
gen_vao=proc_gl("glGenVertexArrays",None,GLsizei,C.POINTER(GLuint))
bind_vao=proc_gl("glBindVertexArray",None,GLuint)
viewport=proc_gl("glViewport",None,GLint,GLint,GLsizei,GLsizei)
draw=proc_gl("glDrawArrays",None,GLenum,GLint,GLsizei)
get_uniform=proc_gl("glGetUniformLocation",GLint,GLuint,C.c_char_p)
uniform1i=proc_gl("glUniform1i",None,GLint,GLint)
uniform1f=proc_gl("glUniform1f",None,GLint,GLfloat)
uniform2f=proc_gl("glUniform2f",None,GLint,GLfloat,GLfloat)
uniform3f=proc_gl("glUniform3f",None,GLint,GLfloat,GLfloat,GLfloat)
read_pixels=proc_gl("glReadPixels",None,GLint,GLint,GLsizei,GLsizei,GLenum,GLenum,C.c_void_p)
gl_get_string=proc_gl("glGetString",C.c_char_p,GLenum)
clear_color=proc_gl("glClearColor",None,GLfloat,GLfloat,GLfloat,GLfloat)
clear_depth=proc_gl("glClearDepth",None,C.c_double)
clear=proc_gl("glClear",None,GLenum)
enable=proc_gl("glEnable",None,GLenum)
depth_func=proc_gl("glDepthFunc",None,GLenum)
depth_mask=proc_gl("glDepthMask",None,C.c_ubyte)
pixel_store=proc_gl("glPixelStorei",None,GLenum,GLint)


def compile_one(kind, source, label):
    sid = create_shader(kind)
    buf = C.c_char_p(source.encode("utf-8"))
    shader_source(sid, 1, C.byref(buf), None)
    compile_shader(sid)
    status = GLint()
    get_shader_iv(sid, 0x8B81, C.byref(status))
    if not status.value:
        log = C.create_string_buffer(32768)
        n = GLsizei()
        get_shader_log(sid, 32768, C.byref(n), log)
        raise RuntimeError(label + " compile failed:\n" + log.value.decode(errors="replace"))
    return sid


def make_program(vsrc, fsrc):
    vs = compile_one(0x8B31, vsrc, "vertex")
    fs = compile_one(0x8B30, fsrc, "fragment")
    program = create_program()
    attach(program, vs)
    attach(program, fs)
    link(program)
    status = GLint()
    get_program_iv(program, 0x8B82, C.byref(status))
    if not status.value:
        log = C.create_string_buffer(32768)
        n = GLsizei()
        get_program_log(program, 32768, C.byref(n), log)
        raise RuntimeError("Program link failed:\n" + log.value.decode(errors="replace"))
    return program


def loc(program, name):
    return get_uniform(program, name.encode("ascii"))

def set1f(program, name, value):
    p = loc(program, name)
    if p >= 0: uniform1f(p, float(value))

def set1i(program, name, value):
    p = loc(program, name)
    if p >= 0: uniform1i(p, int(value))

def set2f(program, name, x, y):
    p = loc(program, name)
    if p >= 0: uniform2f(p, float(x), float(y))

def set3f(program, name, xyz):
    p = loc(program, name)
    if p >= 0: uniform3f(p, *map(float, xyz))

program = make_program(VERT, FRAG)
vao = GLuint()
gen_vao(1, C.byref(vao))
bind_vao(vao)
viewport(0, 0, W, H)
enable(0x0B71)       # GL_DEPTH_TEST
depth_func(0x0203)   # GL_LEQUAL
depth_mask(1)
clear_color(0.002, 0.004, 0.012, 1.0)
clear_depth(1.0)
clear(0x00004000 | 0x00000100)  # color + depth

# Optional synthetic opaque world block for depth-order verification.
# It is drawn nearer than the fractal and must remain visible through the final pass.
use(program)
if os.environ.get("FRAC_TEST_BLOCKER", "1") == "1":
    blocker_fragment = """#version 150 core\nin vec2 vUv;\nout vec4 fragColor;\nvoid main(){ if(vUv.x>0.30) discard; gl_FragDepth=0.92; fragColor=vec4(0.05,0.78,0.18,1.0); }\n"""
    blocker_program = make_program(VERT, blocker_fragment)
    use(blocker_program)
    draw(0x0004, 0, 3)
    use(program)

set2f(program, "uResolution", W, H)
set3f(program, "uCameraOrigin", (0.0, 0.267, 2.02))
set3f(program, "uCameraRight", (1.0, 0.0, 0.0))
set3f(program, "uCameraUp", (0.0, 1.0, 0.0))
set3f(program, "uCameraForward", (0.0, 0.0, -1.0))
set1f(program, "uAspect", W / H)
set1f(program, "uTanHalfFov", math.tan(math.radians(70.0) * 0.5))
set1f(program, "uVolumeRadius", 4.2)
set1f(program, "uNearPlane", 0.05)
set1f(program, "uFarPlane", 512.0)
set1i(program, "uMaxSteps", 128)
set1i(program, "uIterations", 18)
set1f(program, "uStepSafety", 0.62)
draw(0x0004, 0, 3)

# Read the image and depth written by the same shader used by the Fabric renderer.
pixel_store(0x0D05, 1)  # GL_PACK_ALIGNMENT
raw = (C.c_ubyte * (W * H * 4))()
read_pixels(0, 0, W, H, 0x1908, 0x1401, raw)  # RGBA / unsigned byte
image = Image.frombytes("RGBA", (W, H), bytes(raw)).transpose(Image.Transpose.FLIP_TOP_BOTTOM)
image_name = "world-volume-render.png" if os.environ.get("FRAC_TEST_BLOCKER", "1") == "1" else "world-volume-preview.png"
image_path = ROOT / "artifacts" / image_name
image_path.parent.mkdir(parents=True, exist_ok=True)
image.save(image_path)

depth = (C.c_float * (W * H))()
read_pixels(0, 0, W, H, 0x1902, 0x1406, depth)  # DEPTH_COMPONENT / FLOAT
values = list(depth)
hit_depth = [v for v in values if math.isfinite(v) and 0.0 <= v < 0.99999]
background_depth = sum(1 for v in values if v >= 0.99999)

# Confirm that the nearer synthetic world block still occludes the fractal.
pre_overlay = bytes(raw)
green_pixels = sum(1 for i in range(0, len(pre_overlay), 4)
                   if pre_overlay[i] < 60 and pre_overlay[i+1] > 150 and pre_overlay[i+2] < 80)

# Draw a far-depth red overlay. It must fail on fractal pixels (already closer) and
# succeed on discarded/background pixels; this is an integration smoke test for depth writes.
far_overlay = """#version 150 core\nin vec2 vUv;\nout vec4 fragColor;\nvoid main(){ gl_FragDepth=0.99999; fragColor=vec4(1.0,0.0,0.0,1.0); }\n"""
overlay_program = make_program(VERT, far_overlay)
use(overlay_program)
draw(0x0004, 0, 3)
raw_after = (C.c_ubyte * (W * H * 4))()
read_pixels(0, 0, W, H, 0x1908, 0x1401, raw_after)
after = bytes(raw_after)
red_pixels = sum(1 for i in range(0, len(after), 4) if after[i] > 220 and after[i+1] < 30 and after[i+2] < 30)

if len(hit_depth) < 1000:
    raise SystemExit(f"Depth/render smoke failed: only {len(hit_depth)} non-background depth pixels")
if red_pixels < 100:
    raise SystemExit(f"Depth-test smoke failed: no visible far-depth overlay, red={red_pixels}")
if background_depth < 100:
    raise SystemExit(f"Expected discarded background pixels, found {background_depth}")
if os.environ.get("FRAC_TEST_BLOCKER", "1") == "1" and green_pixels < 1000:
    raise SystemExit(f"World-block occlusion smoke failed: green blocker pixels={green_pixels}")

# Render a second view from a point inside the filled Mandelbulb, looking toward
# the nearby escape boundary. This verifies the shader's interior stepping path,
# not just the common outside-to-surface path.
clear_color(0.002, 0.004, 0.012, 1.0)
clear_depth(1.0)
clear(0x00004000 | 0x00000100)
set3f(program, "uCameraOrigin", (0.0, 0.267, 0.82))
set3f(program, "uCameraForward", (0.0, 0.0, 1.0))
set1i(program, "uMaxSteps", 84)
set1i(program, "uIterations", 18)
set1f(program, "uStepSafety", 0.70)
use(program)
draw(0x0004, 0, 3)
inside_raw = (C.c_ubyte * (W * H * 4))()
read_pixels(0, 0, W, H, 0x1908, 0x1401, inside_raw)
inside_image = Image.frombytes("RGBA", (W, H), bytes(inside_raw)).transpose(Image.Transpose.FLIP_TOP_BOTTOM)
inside_path = ROOT / "artifacts" / "world-volume-inside-preview.png"
inside_image.save(inside_path)
inside_depth = (C.c_float * (W * H))()
read_pixels(0, 0, W, H, 0x1902, 0x1406, inside_depth)
inside_hits = sum(1 for v in inside_depth if math.isfinite(v) and 0.0 <= v < 0.99999)
if inside_hits < 100:
    raise SystemExit(f"Interior raymarch smoke failed: only {inside_hits} depth pixels")

print("WORLD_VOLUME_GLSL_COMPILE=PASS")
print("WORLD_VOLUME_GLSL_LINK=PASS")
print(f"EGL={major.value}.{minor.value}")
print(f"OPENGL={gl_get_string(0x1F02).decode()}")
print(f"GLSL={gl_get_string(0x8B8C).decode()}")
print(f"RENDER={W}x{H}")
print(f"DEPTH_HIT_PIXELS={len(hit_depth)}")
print(f"DEPTH_MIN={min(hit_depth):.8f} DEPTH_MAX={max(hit_depth):.8f}")
print(f"BACKGROUND_PIXELS={background_depth}")
print(f"WORLD_BLOCK_OCCLUSION_PIXELS={green_pixels}")
print(f"FAR_OVERLAY_RED_PIXELS={red_pixels}")
print(f"INSIDE_VIEW_DEPTH_PIXELS={inside_hits}")
print(f"INSIDE_OUTPUT={inside_path}")
print(f"OUTPUT={image_path}")
