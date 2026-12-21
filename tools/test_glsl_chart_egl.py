#!/usr/bin/env python3
"""Compile and render the 0.6 GLSL raymarch pass using Mesa EGL (no Minecraft runtime)."""
import ctypes as C
import ctypes.util
import math
import sys
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
VERT = (ROOT / 'src/main/resources/assets/fractalspace/shaders/core/fractalspace_world.vsh').read_text()
FRAG = (ROOT / 'src/main/resources/assets/fractalspace/shaders/core/fractalspace_world.fsh').read_text()
W, H = 640, 420
EGL = C.CDLL(ctypes.util.find_library('EGL'))

def proto(lib, name, restype, *args):
    f = getattr(lib, name); f.restype = restype; f.argtypes = args; return f

ptr = C.c_void_p
int_t = C.c_int
EGL_EGLint = C.c_int
get_proc = proto(EGL, 'eglGetProcAddress', ptr, C.c_char_p)
get_display_ext = C.CFUNCTYPE(ptr, ptr, ptr, ptr)(get_proc(b'eglGetPlatformDisplayEXT'))
if not get_display_ext:
    raise SystemExit('EGL surfaceless platform unavailable')
dpy = get_display_ext(ptr(0x31DD), None, None)  # EGL_PLATFORM_SURFACELESS_MESA
if not dpy: raise SystemExit('eglGetPlatformDisplayEXT failed')
initialize = proto(EGL, 'eglInitialize', C.c_uint, ptr, C.POINTER(int_t), C.POINTER(int_t))
major, minor = int_t(), int_t()
if not initialize(dpy, C.byref(major), C.byref(minor)): raise SystemExit('eglInitialize failed')
bind_api = proto(EGL, 'eglBindAPI', C.c_uint, C.c_uint)
if not bind_api(0x30A2): raise SystemExit('eglBindAPI(OpenGL) failed')
choose = proto(EGL, 'eglChooseConfig', C.c_uint, ptr, C.POINTER(EGL_EGLint), C.POINTER(ptr), int_t, C.POINTER(int_t))
attrs = (EGL_EGLint * 13)(0x3033, 0x0001, 0x3040, 0x0008, 0x3024, 8, 0x3023, 8, 0x3022, 8, 0x3021, 8, 0x3038)
config, count = ptr(), int_t()
if not choose(dpy, attrs, C.byref(config), 1, C.byref(count)) or count.value < 1:
    raise SystemExit('No EGL pbuffer config')
create_surface = proto(EGL, 'eglCreatePbufferSurface', ptr, ptr, ptr, C.POINTER(EGL_EGLint))
surf_attrs = (EGL_EGLint * 5)(0x3057, W, 0x3056, H, 0x3038)
surf = create_surface(dpy, config, surf_attrs)
create_context = proto(EGL, 'eglCreateContext', ptr, ptr, ptr, ptr, C.POINTER(EGL_EGLint))
ctx_attrs = (EGL_EGLint * 7)(0x3098, 3, 0x30FB, 2, 0x30FD, 1, 0x3038)  # 3.2 core
ctx = create_context(dpy, config, None, ctx_attrs)
if not ctx: raise SystemExit('eglCreateContext 3.2 failed')
make_current = proto(EGL, 'eglMakeCurrent', C.c_uint, ptr, ptr, ptr, ptr)
if not make_current(dpy, surf, surf, ctx): raise SystemExit('eglMakeCurrent failed')

GL = C.CDLL(ctypes.util.find_library('GL'))
proc = lambda name, restype, *args: C.CFUNCTYPE(restype, *args)(get_proc(name.encode()))
GLenum=C.c_uint; GLuint=C.c_uint; GLint=C.c_int; GLsizei=C.c_int; GLchar=C.c_char; GLfloat=C.c_float
create_shader=proc('glCreateShader',GLuint,GLenum)
shader_source=proc('glShaderSource',None,GLuint,GLsizei,C.POINTER(C.c_char_p),C.POINTER(GLint))
compile_shader=proc('glCompileShader',None,GLuint)
get_shader_iv=proc('glGetShaderiv',None,GLuint,GLenum,C.POINTER(GLint))
get_shader_log=proc('glGetShaderInfoLog',None,GLuint,GLsizei,C.POINTER(GLsizei),C.c_void_p)
create_program=proc('glCreateProgram',GLuint)
attach=proc('glAttachShader',None,GLuint,GLuint)
link=proc('glLinkProgram',None,GLuint)
get_program_iv=proc('glGetProgramiv',None,GLuint,GLenum,C.POINTER(GLint))
get_program_log=proc('glGetProgramInfoLog',None,GLuint,GLsizei,C.POINTER(GLsizei),C.c_void_p)
use=proc('glUseProgram',None,GLuint)
gen_vao=proc('glGenVertexArrays',None,GLsizei,C.POINTER(GLuint))
bind_vao=proc('glBindVertexArray',None,GLuint)
viewport=proc('glViewport',None,GLint,GLint,GLsizei,GLsizei)
draw=proc('glDrawArrays',None,GLenum,GLint,GLsizei)
get_uniform=proc('glGetUniformLocation',GLint,GLuint,C.c_char_p)
uniform1i=proc('glUniform1i',None,GLint,GLint)
uniform1f=proc('glUniform1f',None,GLint,GLfloat)
uniform2f=proc('glUniform2f',None,GLint,GLfloat,GLfloat)
uniform3f=proc('glUniform3f',None,GLint,GLfloat,GLfloat,GLfloat)
read_pixels=proc('glReadPixels',None,GLint,GLint,GLsizei,GLsizei,GLenum,GLenum,C.c_void_p)
gl_get_string=proc('glGetString',C.c_char_p,GLenum)
clear=proc('glClearColor',None,GLfloat,GLfloat,GLfloat,GLfloat)
clear_buf=proc('glClear',None,GLenum)

def compile_one(kind, src, label):
    sid=create_shader(kind)
    buf=C.c_char_p(src.encode())
    shader_source(sid,1,C.byref(buf),None)
    compile_shader(sid)
    status=GLint(); get_shader_iv(sid,0x8B81,C.byref(status))
    if not status.value:
        log=C.create_string_buffer(16384); n=GLsizei(); get_shader_log(sid,16384,C.byref(n),log)
        raise RuntimeError(label+' compile failed:\n'+log.value.decode(errors='replace'))
    return sid

vs=compile_one(0x8B31,VERT,'vertex'); fs=compile_one(0x8B30,FRAG,'fragment')
program=create_program(); attach(program,vs); attach(program,fs); link(program)
status=GLint(); get_program_iv(program,0x8B82,C.byref(status))
if not status.value:
    log=C.create_string_buffer(16384); n=GLsizei(); get_program_log(program,16384,C.byref(n),log)
    raise RuntimeError('Program link failed:\n'+log.value.decode(errors='replace'))
vao=GLuint(); gen_vao(1,C.byref(vao)); bind_vao(vao)
viewport(0,0,W,H); clear(0.005,0.008,0.025,1); clear_buf(0x4000); use(program)

# Boundary zoom chart mode, matching ZoomChart.defaultMandelbulb().
focus=(0.382813136205154,0.672755802692745,0.254081989501331)
outward=(0.469893718292198,0.825791216998709,0.311879398866492)
forward=tuple(-x for x in outward)
ref=(0,0,1)
def cross(a,b): return (a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0])
def norm(a):
    l=math.sqrt(sum(x*x for x in a)); return tuple(x/l for x in a)
right=norm(cross(ref,forward)); up=norm(cross(forward,right))
scale=0.12
origin=tuple(focus[i]+outward[i]*4.0*scale for i in range(3))

def u1(name,v):
    loc=get_uniform(program,name.encode());
    if loc>=0: uniform1f(loc,v)
def u2(name,a,b):
    loc=get_uniform(program,name.encode());
    if loc>=0: uniform2f(loc,a,b)
def u3(name,v):
    loc=get_uniform(program,name.encode());
    if loc>=0: uniform3f(loc,*map(float,v))
def ui(name,v):
    loc=get_uniform(program,name.encode());
    if loc>=0: uniform1i(loc,v)
u2('uResolution',W,H); u3('uCameraOrigin',origin); u3('uCameraRight',right); u3('uCameraUp',up); u3('uCameraForward',forward)
u1('uAspect',W/H); u1('uTanHalfFov',math.tan(math.radians(70)/2)); u1('uScale',scale); u1('uTime',0.0)
ui('uMaxSteps',128); ui('uIterations',14); u1('uStepSafety',0.62)
draw(0x0004,0,3)
raw=(C.c_ubyte*(W*H*4))(); read_pixels(0,0,W,H,0x1908,0x1401,raw)
img=Image.frombytes('RGBA',(W,H),bytes(raw)).transpose(Image.Transpose.FLIP_TOP_BOTTOM)
out=ROOT/'artifacts'/'minecraft-boundary-zoom-preview.png'; out.parent.mkdir(parents=True,exist_ok=True); img.save(out)
print(f'GLSL_COMPILE=PASS\nGLSL_LINK=PASS\nEGL={major.value}.{minor.value}\nOPENGL={gl_get_string(0x1F02).decode()}\nGLSL={gl_get_string(0x8B8C).decode()}\nRENDER={W}x{H}\nOUTPUT={out}')
