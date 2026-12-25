from upgrade_java import J, R

glsl = '''float fbm(vec2 p){ return ns(p)*0.55+ns(p*2.03+7.1)*0.3+ns(p*4.11+3.7)*0.15; }
float roadD(vec2 p){ vec2 q=abs(p-vec2(0.0,15.0))-vec2(40.0,45.0);
 float d=abs(length(max(q,0.0))+min(max(q.x,q.y),0.0)-30.0);
 if(p.y>-3.0&&p.y<90.0) d=min(d,abs(p.x)); if(abs(p.x)<70.0) d=min(d,abs(p.y)); return d; }
float ln(float d, float hw){ float w=fwidth(d)+0.001; return 1.0-smoothstep(hw-w,hw+w,d); }
vec3 ground(vec3 w, float up, vec3 base){ vec2 p=w.xz;
 float fade=1.0-smoothstep(0.03,0.35,length(fwidth(p)));
 float a=fbm(p*0.06), b=mix(0.5,fbm(p*1.7),fade), c=mix(0.5,ns(p*11.0),fade), d=roadD(p);
 vec3 g=mix(vec3(0.16,0.30,0.08),vec3(0.36,0.47,0.14),smoothstep(0.3,0.7,a));
 g=mix(g,vec3(0.50,0.45,0.22),smoothstep(0.55,0.8,fbm(p*0.025+19.0))*0.7);
 g*=0.72+0.35*b+0.21*c;
 if(base.r>base.g*1.1) g=mix(g,base,0.3);
 vec3 rk=mix(vec3(0.36,0.33,0.30),vec3(0.56,0.50,0.43),fbm(vec2((p.x+p.y)*0.15,w.y*0.9)))*(0.75+0.5*b);
 g=mix(g,rk,max(1.0-smoothstep(0.74,0.90,up),smoothstep(14.0,19.0,w.y+5.0*a)));
 g=mix(g,vec3(0.93,0.95,0.98),smoothstep(22.0,26.0,w.y+6.0*b)*smoothstep(0.6,0.8,up));
 g=mix(g,vec3(0.47,0.42,0.33)*(0.6+0.5*b+0.35*c),ln(d,5.4));
 vec3 ro=vec3(0.15,0.15,0.17)*(0.8+0.25*a+0.2*c);
 ro*=1.0-0.18*ln(abs(d-1.9),0.45);
 ro=mix(ro,vec3(0.90),ln(abs(d-3.55),0.11));
 vec2 q=abs(p-vec2(0.0,15.0))-vec2(40.0,45.0);
 float t=(abs(p.x)<5.0&&p.y>-3.0&&p.y<84.0)?p.y:((abs(p.y)<5.0&&abs(p.x)<64.0)?p.x:(q.x>q.y?p.y:p.x));
 ro=mix(ro,vec3(0.95,0.72,0.10),ln(d,0.11)*step(fract(t/6.0),0.5));
 return mix(g,ro,ln(d,4.2)); }'''

p = J / R
s = p.read_text()
i = s.index('float roadD(vec2 p)')
end = 'return mix(g,r,1.0-smoothstep(3.9,4.1,d)); }'
j = s.index(end, i) + len(end)
s = s[:i] + ' '.join(glsl.split()) + s[j:]

# no old potholes, shoulders, posts or bushes on the roads
anchor = 'float[] cBot, float[] cTop) {'
k = s.index(anchor, s.index('private static void addPart(')) + len(anchor)
s = s[:k] + '\n        if (roadD(tx, tz) < 6f) return;' + s[k:]
s = s.replace('private static void addPart(', '''private static float roadD(float x, float z) {
        float qx = Math.abs(x) - 40f, qz = Math.abs(z - 15f) - 45f;
        float d = Math.abs((float) Math.hypot(Math.max(qx, 0f), Math.max(qz, 0f)) + Math.min(Math.max(qx, qz), 0f) - 30f);
        if (z > -3f && z < 90f) d = Math.min(d, Math.abs(x));
        if (Math.abs(x) < 70f) d = Math.min(d, Math.abs(z));
        return d;
    }

    private static void addPart(''', 1)

# the landscape changed: old saved edits no longer fit
assert '"terrain_"' in s
p.write_text(s.replace('"terrain_"', '"terrain2_"'))
