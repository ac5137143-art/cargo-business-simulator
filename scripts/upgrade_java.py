from pathlib import Path
J = Path(__file__).resolve().parent.parent / 'android/src/com/cbs/game'

def sub(name, old, new):
    p = J / name
    s = p.read_text()
    assert old in s, old
    p.write_text(s.replace(old, new, 1))

R, M = 'SceneRenderer.java', 'MainActivity.java'
glsl = '''uniform float uGround;
float h2(vec2 p){ return fract(sin(dot(p,vec2(12.9898,78.233)))*43758.5453); }
float ns(vec2 p){ vec2 i=floor(p), f=fract(p); f=f*f*(3.0-2.0*f);
 return mix(mix(h2(i),h2(i+vec2(1,0)),f.x), mix(h2(i+vec2(0,1)),h2(i+vec2(1,1)),f.x), f.y); }
float roadD(vec2 p){ float m=(p.y>-3.0&&p.y<92.0)?abs(p.x):1000.0;
 float s=abs(p.x)<80.0?abs(p.y-7.0*sin(p.x*0.06)):1000.0; vec2 q=p-vec2(0.0,10.0);
 float r=abs(length(q)-78.0-9.0*sin(3.0*atan(q.y,q.x))); return min(m,min(s,r)); }
vec3 ground(vec3 w, float up, vec3 base){ vec2 p=w.xz; float a=ns(p*0.22), b=ns(p*2.6);
 vec3 g=mix(vec3(0.17,0.32,0.08),vec3(0.40,0.50,0.16),a)*(0.8+0.4*b);
 g=mix(g,vec3(0.46,0.34,0.19)*(0.8+0.4*b),smoothstep(0.62,0.8,ns(p*0.09)));
 if(base.r>base.g) g=mix(g,base,0.6);
 g=mix(g,vec3(0.43,0.39,0.35)*(0.6+0.8*ns(vec2((p.x+p.y)*0.5,w.y*2.2))),1.0-smoothstep(0.72,0.88,up));
 g=mix(g,vec3(0.93,0.95,0.98),smoothstep(17.0,22.0,w.y+4.0*a));
 float d=roadD(p);
 g=mix(g,vec3(0.50,0.44,0.34)*(0.7+0.6*b),1.0-smoothstep(4.6,6.2,d));
 vec3 r=vec3(0.16,0.16,0.18)*(0.85+0.3*ns(p*9.0));
 if(abs(d-3.5)<0.12) r=vec3(0.9);
 if(d<0.13&&fract((p.x+p.y)*0.18)<0.55) r=vec3(0.96,0.74,0.12);
 return mix(g,r,1.0-smoothstep(3.9,4.1,d)); } '''
p = J / R
head, tail = p.read_text().split('String FS2', 1)
for old, new in (('precision mediump float;', 'precision highp float;'),
                 ('void main(){', ' '.join(glsl.split()) + ' void main(){'),
                 ('vec3 c=vCol*(', 'vec3 al=uGround>0.5?ground(vWorld,n.y,vCol):vCol; vec3 c=al*(')):
    assert old in tail, old
    tail = tail.replace(old, new, 1)
p.write_text(head + 'String FS2' + tail)
sub(R, 'terrain.draw(); veg.draw();', 'int ug = GLES30.glGetUniformLocation(prog2, "uGround"); GLES30.glUniform1f(ug, 1f); terrain.draw(); GLES30.glUniform1f(ug, 0f); veg.draw();')
# sky triangle covered only half the screen
sub(R, 'vUv=p*0.5; gl_Position=vec4(p-1.0,0.0,1.0);', 'vUv=p; gl_Position=vec4(p*2.0-1.0,0.0,1.0);')

# forklift controls and camera
sub(R, 'private final float[] pose = new float[12];', 'private final float[] pose = new float[12];\n    private final float[] forkPose = new float[5];')
sub(R, 'if (camMode != 4 && !freeCam) Native.step(dt, throttle, brake, steer, 0.0f);', 'if (camMode != 4 && !freeCam) { float tk = surface.fork ? 0f : 1f; Native.step(dt, throttle * tk, surface.fork ? 1f : brake, steer * tk, 0.0f); Native.fork(dt, throttle * (1f - tk), steer * (1f - tk), (surface.up ? 1f : 0f) - (surface.down ? 1f : 0f), surface.grab ? 1 : 0, forkPose); }')
sub(R, 'float fx = pose[3], fz = pose[5];', 'float fx = pose[3], fz = pose[5];\n        if (surface.fork) { px = forkPose[0]; py = forkPose[1]; pz = forkPose[2]; fx = forkPose[3]; fz = forkPose[4]; }')
sub('Native.java', 'public static native void truckPose(float[] out);', 'public static native void truckPose(float[] out);\n    public static native void fork(float dt, float drive, float steer, float lift, int grab, float[] out);')
sub('GameSurface.java', 'public volatile boolean left = false;', 'public volatile boolean left = false;\n    public volatile boolean fork, up, down, grab;')
sub(M, 'private void setFlag(', 'private LinearLayout forkPanel;\n\n    private void setFlag(')
sub(M, 'default: break;', 'case 61: surface.up = on; break;\n            case 62: surface.down = on; break;\n            case 63: surface.grab = on; break;\n            default: break;')
buttons = ''.join('holdButton(forkPanel, "%s", 74, 52, %d, 12, COL_STEER, COL_STEER_P);\n        ' % b for b in (('ВИЛЫ ▲', 61), ('ВИЛЫ ▼', 62), ('ЗАХВАТ', 63)))
sub(M, 'actionButton(col, "МЕНЮ", -2);', '''actionButton(col, "МЕНЮ", -2);
        actionButton(col, "ПОГРУЗЧИК", -4);
        forkPanel = new LinearLayout(this);
        ''' + buttons + '''FrameLayout.LayoutParams flp = frameLp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.LEFT);
        flp.leftMargin = dp(38);
        flp.bottomMargin = dp(108);
        root.addView(forkPanel, flp);
        forkPanel.setVisibility(View.GONE);''')
sub(M, 'if (action == -3) {', 'if (action == -4) { if (surface != null) { surface.fork = !surface.fork; forkPanel.setVisibility(surface.fork ? View.VISIBLE : View.GONE); } }\n                else if (action == -3) {')
sub(M, 'ViewGroup.LayoutParams.MATCH_PARENT, dp(34));', 'ViewGroup.LayoutParams.MATCH_PARENT, dp(30));')
