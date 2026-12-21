#!/usr/bin/env python3
"""Compile/link/render the 0.7 signed boundary-chart shader with Mesa EGL."""
import ctypes as C
import ctypes.util
import math
import argparse
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
VERT = (ROOT / 'src/main/resources/assets/fractalspace/shaders/core/fractalspace_world.vsh').read_text()
FRAG = (ROOT / 'src/main/resources/assets/fractalspace/shaders/core/fractalspace_chart.fsh').read_text()
parser = argparse.ArgumentParser(description="Compile and render the Fractal Space 0.7 boundary chart shader.")
parser.add_argument("--depth", type=float, default=-12.0,
                    help="signed camera depth: negative=outside, positive=inside (default: -12)")
parser.add_argument("--width", type=int, default=480)
parser.add_argument("--height", type=int, default=315)
parser.add_argument("--max-steps", type=int, default=160)
parser.add_argument("--iterations", type=int, default=24)
parser.add_argument("--step-safety", type=float, default=0.42)
parser.add_argument("--inside-step", type=float, default=0.018)
parser.add_argument("--output", type=Path, default=ROOT / "artifacts/v07-boundary-zoom-preview.png")
parser.add_argument("--atlas", action="store_true", help="also render an outside-to-inside contact sheet")
args = parser.parse_args()
W, H = args.width, args.height
if W < 64 or H < 64:
    raise SystemExit("width and height must be at least 64")
EGL = C.CDLL(ctypes.util.find_library('EGL'))

def proto(lib, name, restype, *args):
    f = getattr(lib, name); f.restype = restype; f.argtypes = args; return f

ptr = C.c_void_p
int_t = C.c_int
get_proc = proto(EGL, 'eglGetProcAddress', ptr, C.c_char_p)
get_display_ext = C.CFUNCTYPE(ptr, ptr, ptr, ptr)(get_proc(b'eglGetPlatformDisplayEXT'))
if not get_display_ext: raise SystemExit('EGL surfaceless platform unavailable')
dpy = get_display_ext(ptr(0x31DD), None, None)
if not dpy: raise SystemExit('eglGetPlatformDisplayEXT failed')
initialize = proto(EGL, 'eglInitialize', C.c_uint, ptr, C.POINTER(int_t), C.POINTER(int_t))
major, minor = int_t(), int_t()
if not initialize(dpy, C.byref(major), C.byref(minor)): raise SystemExit('eglInitialize failed')
bind_api = proto(EGL, 'eglBindAPI', C.c_uint, C.c_uint)
if not bind_api(0x30A2): raise SystemExit('eglBindAPI(OpenGL) failed')
choose = proto(EGL, 'eglChooseConfig', C.c_uint, ptr, C.POINTER(int_t), C.POINTER(ptr), int_t, C.POINTER(int_t))
attrs = (int_t * 13)(0x3033, 0x0001, 0x3040, 0x0008, 0x3024, 8, 0x3023, 8, 0x3022, 8, 0x3021, 8, 0x3038)
config, count = ptr(), int_t()
if not choose(dpy, attrs, C.byref(config), 1, C.byref(count)) or count.value < 1:
    raise SystemExit('No EGL pbuffer config')
create_surface = proto(EGL, 'eglCreatePbufferSurface', ptr, ptr, ptr, C.POINTER(int_t))
surf_attrs = (int_t * 5)(0x3057, W, 0x3056, H, 0x3038)
surf = create_surface(dpy, config, surf_attrs)
create_context = proto(EGL, 'eglCreateContext', ptr, ptr, ptr, ptr, C.POINTER(int_t))
ctx_attrs = (int_t * 7)(0x3098, 3, 0x30FB, 2, 0x30FD, 1, 0x3038)
ctx = create_context(dpy, config, None, ctx_attrs)
if not ctx: raise SystemExit('eglCreateContext 3.2 failed')
make_current = proto(EGL, 'eglMakeCurrent', C.c_uint, ptr, ptr, ptr, ptr)
if not make_current(dpy, surf, surf, ctx): raise SystemExit('eglMakeCurrent failed')

GL = C.CDLL(ctypes.util.find_library('GL'))
proc = lambda name, restype, *args: C.CFUNCTYPE(restype, *args)(get_proc(name.encode()))
GLenum=C.c_uint; GLuint=C.c_uint; GLint=C.c_int; GLsizei=C.c_int; GLfloat=C.c_float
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

vs=compile_one(0x8B31,VERT,'vertex'); fs=compile_one(0x8B30,FRAG,'chart fragment')
program=create_program(); attach(program,vs); attach(program,fs); link(program)
status=GLint(); get_program_iv(program,0x8B82,C.byref(status))
if not status.value:
    log=C.create_string_buffer(16384); n=GLsizei(); get_program_log(program,16384,C.byref(n),log)
    raise RuntimeError('Program link failed:\n'+log.value.decode(errors='replace'))
vao=GLuint(); gen_vao(1,C.byref(vao)); bind_vao(vao)
viewport(0,0,W,H); clear(0.002,0.004,0.018,1); clear_buf(0x00004000); use(program)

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

focus=(0.3842545088136888,0.6735291169556537,0.2544179988264286)
forward=(0.1916793541363932,-0.9281840885988932,-0.3189566159679042)
# right = normalize((0,0,1) x forward)
def norm(v):
    l=math.sqrt(sum(x*x for x in v)); return tuple(x/l for x in v)
right=norm(( -forward[1], forward[0], 0.0))
up=norm((forward[1]*right[2]-forward[2]*right[1],
         forward[2]*right[0]-forward[0]*right[2],
         forward[0]*right[1]-forward[1]*right[0]))
initial_scale=0.12
depth_scale=6.0
smoothing=1.0
inward_extent=0.45
normal_depth_scale=128.0

u2('uResolution',W,H)
u3('uCameraRight',(0.0,0.0,-1.0)); u3('uCameraUp',(0.0,1.0,0.0)); u3('uCameraForward',(1.0,0.0,0.0))
u3('uChartFocus',focus); u3('uChartRight',right); u3('uChartUp',up); u3('uChartForward',forward)
u1('uChartInitialScale',initial_scale); u1('uChartDepthScale',depth_scale)
u1('uChartSmoothing',smoothing); u1('uChartInwardExtent',inward_extent)
u1('uChartNormalDepthScale',normal_depth_scale)
u1('uAspect',W/H); u1('uTanHalfFov',math.tan(math.radians(70)/2)); u1('uTime',0.0)
ui('uMaxSteps',args.max_steps); ui('uIterations',args.iterations); u1('uStepSafety',args.step_safety); u1('uInsideStep',args.inside_step)

def render_at_depth(depth, output_path):
    u3('uCameraOrigin',(0.0,0.0,depth))
    draw(0x0004,0,3)
    raw=(C.c_ubyte*(W*H*4))(); read_pixels(0,0,W,H,0x1908,0x1401,raw)
    image=Image.frombytes('RGBA',(W,H),bytes(raw)).transpose(Image.Transpose.FLIP_TOP_BOTTOM)
    output_path.parent.mkdir(parents=True,exist_ok=True); image.save(output_path)
    rgb=image.convert('RGB').tobytes()
    non_background=sum(1 for i in range(0,len(rgb),3)
                       if max(rgb[i],rgb[i+1],rgb[i+2])>28)
    return image, non_background

out=args.output if args.output.is_absolute() else ROOT/args.output
img, non_bg=render_at_depth(args.depth,out)
if non_bg < W*H//100:
    raise SystemExit('Chart preview appears almost empty; refusing false-positive validation.')

atlas_path=ROOT/'artifacts'/'v07-boundary-crossing-atlas.png'
if args.atlas:
    panel_depths=(-24.0,-8.0,8.0,24.0)
    panels=[]
    counts=[]
    for depth in panel_depths:
        frame,count=render_at_depth(depth, ROOT/'artifacts'/'v07-frames'/f'boundary-depth-{depth:+.0f}.png')
        panels.append(frame.resize((W//2,H//2),Image.Resampling.LANCZOS))
        counts.append(count)
    sheet=Image.new('RGB',(W,H+34),(8,12,28))
    for index,panel in enumerate(panels):
        x=(index%2)*(W//2); y=(index//2)*(H//2)
        sheet.paste(panel,(x,y))
    from PIL import ImageDraw
    draw_text=ImageDraw.Draw(sheet)
    for index,depth in enumerate(panel_depths):
        x=(index%2)*(W//2)+9; y=(index//2)*(H//2)+8
        side='OUTSIDE' if depth<0 else 'INSIDE'
        draw_text.text((x,y),f'{side}  d={depth:+.0f}',fill=(245,248,255))
    sheet.save(atlas_path)
    print('CROSSING_DEPTHS=' + ','.join(f'{v:+.0f}' for v in panel_depths))
    print('CROSSING_NON_BACKGROUND=' + ','.join(str(v) for v in counts))

print(f'CHART_GLSL_COMPILE=PASS\nCHART_GLSL_LINK=PASS\nEGL={major.value}.{minor.value}\nOPENGL={gl_get_string(0x1F02).decode()}\nGLSL={gl_get_string(0x8B8C).decode()}\nRENDER={W}x{H}\nCAMERA_DEPTH={args.depth:+.4f}\nCAMERA_SIDE={"OUTSIDE" if args.depth < 0 else "INSIDE" if args.depth > 0 else "BOUNDARY"}\nNON_BACKGROUND_PIXELS={non_bg}\nOUTPUT={out}')
if args.atlas:
    print(f'CROSSING_ATLAS={atlas_path}')
