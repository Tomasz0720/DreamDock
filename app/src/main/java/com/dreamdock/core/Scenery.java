package com.dreamdock.core;

import android.opengl.GLES20;
import android.opengl.GLES30;
import java.util.Random;

/** The place around the viewer, plus a small blurred copy of it that glass uses for its frosting. */
final class Scenery {
    static final float FLOOR = -1.6f;
    private static final int FACE = 128;
    private static final float[] WHITE = {1, 1, 1, 1};

    /** One moment of the day. */
    private static final class Mood {
        final float[] low, glow, mid, top, sun, ambient; final float height, stars;
        Mood(float[] low, float[] glow, float[] mid, float[] top, float[] sun, float[] ambient, float height, float stars) {
            this.low = low; this.glow = glow; this.mid = mid; this.top = top; this.sun = sun; this.ambient = ambient; this.height = height; this.stars = stars;
        }
    }
    private static float[] c(float r, float g, float b) { return new float[]{r, g, b}; }
    private static final Mood[] DAY = {
        new Mood(c(.62f,.55f,.68f), c(1.0f,.74f,.58f), c(.50f,.58f,.80f), c(.20f,.34f,.62f), c(1.0f,.72f,.50f), c(.30f,.32f,.42f), .09f, .10f),
        new Mood(c(.70f,.82f,.92f), c(.86f,.90f,.93f), c(.36f,.60f,.88f), c(.10f,.30f,.66f), c(1.0f,.95f,.86f), c(.38f,.44f,.54f), .62f, 0),
        new Mood(c(.44f,.29f,.46f), c(1.0f,.55f,.32f), c(.30f,.22f,.46f), c(.06f,.08f,.22f), c(1.0f,.52f,.28f), c(.21f,.17f,.30f), .045f, .45f),
        new Mood(c(.07f,.10f,.20f), c(.10f,.13f,.24f), c(.030f,.05f,.13f), c(.008f,.014f,.045f), c(.24f,.29f,.42f), c(.075f,.095f,.16f), -.12f, 1f),
    };

    private final Look look;
    private Shader sky, land, water, points, planet, studio, photo;
    private Mesh dome, stars, quadDisc, lakeLand, dunes, north, deck, ball, pad, photoDome;
    float[] low, glow, mid, top, sun, ambient, sunDir, moonDir = norm(-.50f, .46f, -.73f);
    float starAmount, time;
    private int photoTexture;
    private boolean photoReady;

    int blurTexture;
    private final int[] blurFbo = new int[2];
    private int facesLeft = 6;
    private float refreshIn;

    Scenery(Look l) { look = l; }

    void init() {
        sky = new Shader(Shader.VERT, Shader.PREC + Shader.VARY + Shader.SKY +
            "uniform vec4 uTint; void main(){ gl_FragColor=vec4((sky(normalize(vWorld))+dither())*uTint.rgb,1.0); }");
        // The normal's x and z travel in the texture coordinate; alpha is how shiny the ground is.
        land = new Shader(Shader.VERT, Shader.PREC + Shader.VARY + Shader.SKY +
            "uniform vec4 uTint; uniform vec3 uAmbient; uniform float uFog; uniform float uGrain;\n" +
            "void main(){ float dist=length(vWorld); vec3 d=vWorld/dist;\n" +
            " vec3 n=vec3(vUv.x,sqrt(max(0.0,1.0-dot(vUv,vUv))),vUv.y);\n" +
            " float near=exp(-dist*0.05);\n" +
            " float g=noise(vWorld.xz*uGrain)-0.5+(noise(vWorld.xz*uGrain*6.1)-0.5)*0.7*near;\n" +
            " n=normalize(n+vec3(g,0.0,-g)*0.13);\n" +
            " vec3 l=uSunCol*max(dot(n,normalize(uSunDir+vec3(0.0,0.10,0.0))),0.0)*1.25;\n" +
            " vec3 c=vCol.rgb*(1.0+g*0.16)*(l+uAmbient*(0.65+0.55*n.y));\n" +
            " c+=vCol.a*uSunCol*pow(max(dot(reflect(d,n),uSunDir),0.0),24.0)*0.35;\n" +
            " vec3 air=haze(d);\n" +
            " c=mix(air,c,exp(-dist*uFog)); gl_FragColor=vec4((c+dither())*uTint.rgb,1.0); }");
        water = new Shader(Shader.VERT, Shader.PREC + Shader.VARY + Shader.SKY +
            "uniform vec4 uTint; uniform vec3 uAmbient;\n" +
            "void main(){ float dist=length(vWorld.xz); vec3 d=normalize(vWorld);\n" +
            " vec2 p=vWorld.xz; float k=1.0/(1.0+dist*0.035);\n" +
            " float a=noise(p*0.55+vec2(uTime*0.10,uTime*0.07))-0.5; float b=noise(p*1.7-vec2(uTime*0.16,uTime*0.05))-0.5; float e=noise(p*5.0+uTime*0.30)-0.5;\n" +
            " vec3 n=normalize(vec3((a+b*0.6+e*0.3)*0.20*k,1.0,(b-a*0.7+e*0.3)*0.20*k));\n" +
            " vec3 r=reflect(d,n); r.y=abs(r.y)+0.01; r=normalize(r);\n" +
            " float f=0.06+0.94*pow(1.0-max(dot(-d,n),0.0),4.0);\n" +
            // Hills stand between the water and the lowest part of the sky, so their reflection is darker.
            " vec3 s=sky(r); s=mix(s*0.42+uAmbient*0.12,s,smoothstep(0.03,0.20,r.y+(a+b)*0.05));\n" +
            " vec3 c=mix(uAmbient*vec3(0.16,0.34,0.42)+uTop*0.10,s,f);\n" +
            " c=mix(haze(d),c,exp(-dist*0.0012));\n" +
            " gl_FragColor=vec4((c+dither())*uTint.rgb,1.0); }");
        points = new Shader(Shader.VERT, Shader.PREC + Shader.VARY +
            "uniform vec4 uTint; void main(){ float d=max(1.0-length(vUv*2.0-1.0),0.0); gl_FragColor=vec4(vCol.rgb*uTint.rgb*d*d*1.6,1.0); }");
        planet = new Shader(Shader.VERT, Shader.PREC + Shader.VARY + Shader.NOISE + Shader.DITHER +
            "uniform vec4 uTint; uniform float uTime; uniform vec3 uSunDir; uniform vec3 uCentre; uniform vec3 uHue;\n" +
            "void main(){ vec3 n=normalize(vWorld-uCentre); vec3 v=normalize(-vWorld);\n" +
            // Summing three flat projections avoids the seam a wrapped map would have.
            " float t=uTime*0.0025; float cs=cos(t),sn=sin(t); vec3 q=vec3(n.x*cs-n.z*sn,n.y*0.55-n.x*0.2,n.x*sn+n.z*cs);\n" +
            " vec2 a=q.xy*7.0+3.0,b=q.yz*7.0+11.0,e=q.zx*7.0+23.0; vec2 k=vec2(noise(a*1.6+t),noise(b*1.6))*1.4;\n" +
            " float w=(noise(a+k)+noise(b+k)+noise(e+k))/3.0*0.62+(noise(a*3.7+k)+noise(b*3.9)+noise(e*4.1))/3.0*0.25+(noise(a*11.0)+noise(b*12.0)+noise(e*13.0))/3.0*0.13;\n" +
            " float land=smoothstep(0.515,0.545,w);\n" +
            " vec2 v2=vec2(t*2.0,0.0); float y=(noise(a*1.4+k*1.7+v2)+noise(b*1.5+k*1.3)+noise(e*1.3+k*1.9))/3.0*0.60+(noise(a*5.0+k*2.0+v2)+noise(e*5.5+k))/2.0*0.27+noise(e*17.0+k*3.0)*0.13;\n" +
            " float cl=smoothstep(0.46,0.66,y);\n" +
            " vec3 c=mix(vec3(0.03,0.13,0.30),mix(vec3(0.16,0.24,0.12),vec3(0.42,0.33,0.20),noise(a*3.1)),land);\n" +
            " c=mix(c,vec3(0.90,0.93,0.97),max(cl,smoothstep(0.90,0.97,abs(q.x)+w*0.12)));\n" +
            " float l=dot(n,uSunDir); c*=smoothstep(-0.12,0.45,l)*1.15+0.006;\n" +
            " float rim=pow(1.0-max(dot(n,v),0.0),3.0); c+=vec3(0.25,0.52,1.0)*rim*smoothstep(-0.25,0.5,l)*0.95;\n" +
            " gl_FragColor=vec4((c+dither())*uTint.rgb,1.0); }");
        studio = new Shader(Shader.VERT, Shader.PREC + Shader.VARY + Shader.DITHER +
            "uniform vec4 uTint; uniform float uLevel; uniform vec3 uHue;\n" +
            "void main(){ vec3 d=normalize(vWorld); float lev=mix(0.035,0.62,uLevel*uLevel);\n" +
            " vec3 base=mix(vec3(0.80,0.84,0.95),vec3(1.0),uLevel);\n" +
            " float wall=0.55+0.45*smoothstep(-0.40,0.75,d.y); float pool=0.0;\n" +
            " if(d.y<-0.001){ vec2 p=d.xz/-d.y*1.6; pool=exp(-dot(p-vec2(0.0,-3.2),p-vec2(0.0,-3.2))*0.035); wall=mix(0.62,0.62*pool+0.34,smoothstep(0.0,-0.35,d.y)); }\n" +
            " vec3 c=base*lev*wall; float back=exp(-dot(d-vec3(0.0,0.10,-1.0),d-vec3(0.0,0.10,-1.0))*2.2);\n" +
            " c+=mix(vec3(1.0),uHue,0.55)*(0.10+0.14*uLevel)*back; c+=uHue*pool*0.035;\n" +
            " gl_FragColor=vec4((c+dither())*uTint.rgb,1.0); }");
        photo = new Shader(Shader.VERT, Shader.PREC + Shader.VARY +
            "uniform vec4 uTint; uniform sampler2D uTex; void main(){ gl_FragColor=vec4(texture2D(uTex,vUv).rgb*uTint.rgb,1.0); }");
        build();

        int[] t = new int[2];
        GLES20.glGenTextures(2, t, 0);
        blurTexture = t[0];
        photoTexture = t[1];
        photoReady = false;
        GLES20.glBindTexture(GLES20.GL_TEXTURE_CUBE_MAP, blurTexture);
        for (int f = 0; f < 6; f++)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_CUBE_MAP_POSITIVE_X + f, 0, GLES30.GL_RGBA8, FACE, FACE, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_CUBE_MAP);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_CUBE_MAP, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_CUBE_MAP, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        Glass.limitBlur();
        GLES20.glGenFramebuffers(1, blurFbo, 0);
        GLES20.glGenRenderbuffers(1, blurFbo, 1);
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, blurFbo[1]);
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, FACE, FACE);
        changed();
    }

    /** Call when anything about the look of the place changed. */
    void changed() { facesLeft = 6; mix(); }

    void setPhoto(Paint2D picture) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, photoTexture);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        picture.upload();
        photoReady = true;
        changed();
    }

    private void mix() {
        float t = M.clamp(look.time(), 0, 1) * (DAY.length - 1);
        int i = (int) Math.min(DAY.length - 2, Math.floor(t));
        float k = t - i;
        k = k * k * (3 - 2 * k);
        Mood a = DAY[i], b = DAY[i + 1];
        low = mix(a.low, b.low, k); glow = mix(a.glow, b.glow, k); mid = mix(a.mid, b.mid, k); top = mix(a.top, b.top, k);
        sun = mix(a.sun, b.sun, k); ambient = mix(a.ambient, b.ambient, k);
        starAmount = a.stars + (b.stars - a.stars) * k;
        float h = a.height + (b.height - a.height) * k;
        sunDir = norm(.46f, h, -.88f);
        if (h < 0) sunDir = norm(-.5f, .46f, -.73f);       // after sunset the moon lights the ground
        if (look.place == Look.ORBIT) sunDir = norm(.75f, .42f, .35f);
    }
    private static float[] mix(float[] a, float[] b, float k) { return new float[]{a[0]+(b[0]-a[0])*k, a[1]+(b[1]-a[1])*k, a[2]+(b[2]-a[2])*k}; }
    static float[] norm(float x, float y, float z) { float n = (float) Math.sqrt(x*x+y*y+z*z); return new float[]{x/n, y/n, z/n}; }

    void update(float dt) {
        if (look.motion) time += dt;
        refreshIn -= dt;
        // Moving skies change the frosting too, slowly enough to refresh one side at a time.
        if (facesLeft == 0 && refreshIn <= 0 && look.motion && look.place == Look.NORTH) { facesLeft = 6; refreshIn = 1.5f; }
        if (facesLeft > 0) blurFace(--facesLeft);
    }

    private void blurFace(int f) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, blurFbo[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_CUBE_MAP_POSITIVE_X + f, blurTexture, 0);
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, blurFbo[1]);
        GLES20.glViewport(0, 0, FACE, FACE);
        // Standard cube map face axes: right, up and forward of each camera.
        float[][] r = {{0,0,-1},{0,0,1},{1,0,0},{1,0,0},{1,0,0},{-1,0,0}}, u = {{0,-1,0},{0,-1,0},{0,0,1},{0,0,-1},{0,-1,0},{0,-1,0}},
                w = {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
        float[] view = {r[f][0],u[f][0],-w[f][0],0, r[f][1],u[f][1],-w[f][1],0, r[f][2],u[f][2],-w[f][2],0, 0,0,0,1};
        begin();
        draw(M.mul(M.frustum(1, 1, 1, 1, .1f, 3000), view), 1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_CUBE_MAP, blurTexture);
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_CUBE_MAP);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
    }

    /** Fills the frosting completely; used once at start so the first glass is not black. */
    void finishBlur() { while (facesLeft > 0) blurFace(--facesLeft); }

    static void begin() {
        GLES20.glDepthMask(true);
        GLES20.glClearColor(0, 0, 0, 1);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthFunc(GLES20.GL_LEQUAL);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    private void paletteTo(Shader s) {
        s.use();
        s.set3("uLow", low); s.set3("uGlow", glow); s.set3("uMid", mid); s.set3("uTop", top);
        s.set3("uSunDir", sunDir); s.set3("uSunCol", sun); s.set3("uMoonDir", moonDir); s.set3("uAmbient", ambient);
        s.set("uMoon", M.clamp(starAmount * 1.4f - .2f, 0, 1));
        s.set("uAurora", look.place == Look.NORTH ? M.clamp(starAmount * 1.3f - .3f, 0, 1) : 0);
        s.set("uCloud", look.place == Look.NORTH ? .35f * (1 - starAmount) : (look.place == Look.DUNES ? .25f : .8f) * (1 - .8f * starAmount));
        s.set("uTime", time % 3600);
    }

    void draw(float[] vp, float dim) {
        float b = dim * (.12f + .88f * look.light);
        float[] tint = {b, b, b, 1}, id = M.identity();
        if (look.place == Look.PHOTO && photoReady) {
            GLES20.glDepthMask(false);
            photo.use();
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, photoTexture);
            draw(photo, photoDome, vp, id, tint);
            GLES20.glDepthMask(true);
            return;
        }
        if (look.place == Look.STUDIO || look.place == Look.PHOTO) {
            int a = look.accentColor();
            GLES20.glDepthMask(false);
            studio.use();
            studio.set("uLevel", 1 - look.time());
            studio.set3("uHue", new float[]{(a >> 16 & 255)/255f, (a >> 8 & 255)/255f, (a & 255)/255f});
            draw(studio, dome, vp, id, tint);
            GLES20.glDepthMask(true);
            return;
        }
        if (look.place == Look.ORBIT) { drawOrbit(vp, tint); return; }

        paletteTo(land);
        boolean n = look.place == Look.NORTH, s = look.place == Look.DUNES;
        land.set("uFog", n ? .0011f : s ? .0016f : .00095f);
        land.set("uGrain", n ? 2.6f : s ? 5f : .05f);
        draw(land, n ? north() : s ? dunes() : lakeLand(), vp, id, tint);
        if (look.place == Look.LAKE) {
            land.set("uGrain", 3f);
            draw(land, deck, vp, id, tint);
            paletteTo(water);
            draw(water, quadDisc, vp, id, tint);
        }
        // The sky costs the most per pixel, so it comes last and only fills what is still open.
        GLES20.glDepthMask(false);
        paletteTo(sky);
        draw(sky, dome, vp, id, tint);
        if (starAmount > .01f) drawStars(vp, b * starAmount);
        GLES20.glDepthMask(true);
    }

    private void drawStars(float[] vp, float b) {
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE);
        points.use();
        draw(points, stars, vp, M.identity(), new float[]{b, b, b, 1});
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    private void drawOrbit(float[] vp, float[] tint) {
        GLES20.glDepthMask(false);
        drawStars(vp, tint[0]);
        GLES20.glDepthMask(true);
        planet.use();
        planet.set("uTime", time % 36000);
        planet.set3("uSunDir", sunDir);
        float[] at = {0, -640, -760};
        planet.set3("uCentre", at);
        draw(planet, ball, vp, M.mul(M.translate(at[0], at[1], at[2]), M.scale(700, 700, 700)), tint);
        land.use();
        paletteTo(land);
        land.set3("uAmbient", c(.10f, .13f, .20f)); land.set3("uSunCol", c(.9f, .92f, 1));
        land.set("uFog", 0); land.set("uGrain", 2);
        draw(land, pad, vp, M.identity(), tint);
    }

    private static void draw(Shader s, Mesh mesh, float[] vp, float[] model, float[] tint) {
        GLES20.glUniformMatrix4fv(s.at("uMvp"), 1, false, M.mul(vp, model), 0);
        GLES20.glUniformMatrix4fv(s.at("uModel"), 1, false, model, 0);
        GLES20.glUniform4fv(s.at("uTint"), 1, tint, 0);
        mesh.draw();
    }

    // ------------------------------------------------------------ geometry

    private interface Ground { float height(float x, float z); float[] colour(float x, float z, float h, float steep); }

    private static float hash(int x, int z, int seed) {
        int n = x * 374761393 + z * 668265263 + seed * 1274126177;
        n = (n ^ n >>> 13) * 1274126177;
        return ((n ^ n >>> 16) & 0xffffff) / (float) 0xffffff;
    }

    private static float noise(float x, float z, int seed) {
        int i = (int) Math.floor(x), j = (int) Math.floor(z);
        float f = x - i, g = z - j;
        f = f*f*f*(f*(f*6-15)+10); g = g*g*g*(g*(g*6-15)+10);
        float a = hash(i, j, seed), b = hash(i+1, j, seed), c = hash(i, j+1, seed), d = hash(i+1, j+1, seed);
        return a + (b-a)*f + (c-a)*g + (a-b-c+d)*f*g;
    }

    /** Sharp crests and rounded valleys, 0..1. */
    private static float ridged(float x, float z, int octaves, int seed) {
        float sum = 0, amp = .5f, last = 1, norm = 0;
        for (int i = 0; i < octaves; i++) {
            float v = 1 - Math.abs(2*noise(x, z, seed+i) - 1);
            v *= v;
            sum += v * amp * last; norm += amp;
            last = M.clamp(v * 1.6f, 0, 1);
            float nx = x*1.62f + z*1.21f + 7.3f; z = z*1.62f - x*1.21f + 3.1f; x = nx;
            amp *= .5f;
        }
        return sum / norm;
    }

    private static float smooth(float a, float b, float v) { v = M.clamp((v-a)/(b-a), 0, 1); return v*v*(3-2*v); }

    /** Polar grid: fine near the viewer, coarse far away. */
    private static Mesh ground(Ground g, float inner, float outer, int rings, int spokes) {
        float[][][] p = new float[rings+1][spokes][], c = new float[rings+1][spokes][];
        for (int i = 0; i <= rings; i++) for (int j = 0; j < spokes; j++) {
            float r = inner * (float) Math.pow(outer / inner, i / (double) rings);
            double a = 2*Math.PI*(j + (i & 1) * .5)/spokes;
            float x = (float) Math.sin(a)*r, z = (float) -Math.cos(a)*r, h = g.height(x, z), e = Math.max(.15f, r*.012f);
            float dx = (g.height(x+e, z) - g.height(x-e, z))/(2*e), dz = (g.height(x, z+e) - g.height(x, z-e))/(2*e);
            float n = (float) Math.sqrt(dx*dx + dz*dz + 1);
            p[i][j] = new float[]{x, h, z, -dx/n, -dz/n};
            c[i][j] = g.colour(x, z, h, 1 - 1/n);
        }
        Mesh m = new Mesh();
        if (inner < 1) for (int j = 0; j < spokes; j++) {            // close the middle, right under the viewer
            float[] a = p[0][j], b = p[0][(j+1) % spokes];
            m.vert(0, g.height(0, 0), 0, c[0][j], 0, 0).vert(a[0], a[1], a[2], c[0][j], a[3], a[4]).vert(b[0], b[1], b[2], c[0][j], b[3], b[4]);
        }
        for (int i = 0; i < rings; i++) for (int j = 0; j < spokes; j++) {
            int k = (j+1) % spokes;
            int[][] t = (i & 1) == 0 ? new int[][]{{i,j},{i,k},{i+1,j},{i,k},{i+1,k},{i+1,j}} : new int[][]{{i,j},{i,k},{i+1,k},{i,j},{i+1,k},{i+1,j}};
            for (int[] q : t) { float[] v = p[q[0]][q[1]]; m.vert(v[0], v[1], v[2], c[q[0]][q[1]], v[3], v[4]); }
        }
        return m.build();
    }

    private void build() {
        Random r = new Random(11);
        dome = Mesh.sphere(2500, -180, 180, 24, 12);
        photoDome = Mesh.sphere(500, -180, 180, 64, 32);
        ball = Mesh.sphere(1, -180, 180, 96, 64);

        stars = new Mesh();
        for (int i = 0; i < 1100; i++) {
            double a = r.nextDouble()*Math.PI*2, y = -.5 + 1.5*r.nextDouble(), k = Math.sqrt(Math.max(0, 1-y*y));
            if (y > 1) continue;
            float d = 2000, s = 2.6f + 7f*(float) Math.pow(r.nextFloat(), 9), b = .22f + .78f*(float) Math.pow(r.nextFloat(), 2.2);
            float warm = r.nextFloat();
            float[] col = {b*(.82f+.18f*warm), b*.92f, b*(1 - .22f*warm), 1};
            float cx = (float) (Math.sin(a)*k*d), cy = (float) (y*d), cz = (float) (-Math.cos(a)*k*d);
            float rx = (float) Math.cos(a)*s, rz = (float) Math.sin(a)*s, ux = (float) (-Math.sin(a)*y)*s, uy = (float) k*s, uz = (float) (Math.cos(a)*y)*s;
            float[][] q = {{-1,-1},{1,-1},{1,1},{-1,-1},{1,1},{-1,1}};
            for (float[] e : q) stars.vert(cx+rx*e[0]+ux*e[1], cy+uy*e[1], cz+rz*e[0]+uz*e[1], col, e[0]*.5f+.5f, e[1]*.5f+.5f);
        }
        stars.build();

        quadDisc = new Mesh();
        float[] rr = {0, 5, 30, 150, 1400};
        for (int i = 0; i < 48; i++) for (int j = 0; j < 4; j++) {
            double a = i*Math.PI/24, b = (i+1)*Math.PI/24;
            quadDisc.quad(at(a, rr[j]), at(b, rr[j]), at(b, rr[j+1]), at(a, rr[j+1]), WHITE, WHITE);
        }
        quadDisc.build();
        buildFloors(r);
        lakeLand = dunes = north = null;
    }

    private Mesh lakeLand() {
        if (lakeLand == null) lakeLand = ground(new Ground() {
            @Override public float height(float x, float z) {
                float d = (float) Math.hypot(x, z), shore = 150 + 90*noise(x*.006f+3, z*.006f, 5);
                float rise = smooth(shore, 620, d), m = ridged(x*.0030f, z*.0030f, 6, 21);
                return -6 + smooth(shore-40, shore+60, d)*9 + rise*(26 + 215*m) * (.62f + .5f*noise(x*.0016f, z*.0016f, 9));
            }
            @Override public float[] colour(float x, float z, float h, float steep) {
                float snow = smooth(125, 190, h + 60*noise(x*.02f, z*.02f, 3)) * (1 - smooth(.20f, .40f, steep + .16f*noise(x*.035f, z*.035f, 7)));
                float wood = (1 - smooth(60, 125, h + 30*noise(x*.03f, z*.03f, 4))) * (1 - smooth(.30f, .5f, steep));
                float[] rock = {.36f, .34f, .35f}, trees = {.085f, .135f, .095f}, white = {.78f, .81f, .88f};
                float[] k = mix(mix(rock, trees, wood), white, snow);
                return new float[]{k[0], k[1], k[2], .1f*snow};
            }
        }, 110, 1300, 54, 260);
        return lakeLand;
    }

    private Mesh dunes() {
        if (dunes == null) dunes = ground(new Ground() {
            @Override public float height(float x, float z) {
                float d = (float) Math.hypot(x, z), away = smooth(3, 60, d);
                float wx = x + 34*noise(x*.011f, z*.011f, 2), wz = z + 34*noise(x*.011f+9, z*.011f, 3);
                float big = crest(wx*.0041f + wz*.0062f, .5f + .5f*noise(wx*.004f, wz*.004f, 40)) * (.35f + .9f*noise(x*.0032f+4, z*.0032f, 41));
                float small = crest(wx*.017f - wz*.021f, .4f + .6f*noise(wx*.012f, wz*.012f, 44));
                return FLOOR + big*78*smooth(30, 360, d) + small*5.5f*smooth(9, 60, d) - 1.6f*smooth(6, 30, d);
            }
            /** Long gentle windward side, short steep lee side. */
            private float crest(float at, float strength) {
                float f = at - (float) Math.floor(at);
                float v = f < .70f ? f/.70f : (1-f)/.30f;
                return v*v*(1.6f - .6f*v) * strength;
            }
            @Override public float[] colour(float x, float z, float h, float steep) {
                float v = .90f + .14f*noise(x*.05f, z*.05f, 8);
                return new float[]{.86f*v, .60f*v, .37f*v, .05f};
            }
        }, .6f, 1200, 120, 220);
        return dunes;
    }

    private Mesh north() {
        if (north != null) return north;
        Random r = new Random(5);
        final Mesh pines = new Mesh();
        final Ground snow = new Ground() {
            @Override public float height(float x, float z) {
                float d = (float) Math.hypot(x, z);
                float roll = 2.6f*(noise(x*.035f, z*.035f, 60) - .45f)*smooth(5, 40, d);
                return FLOOR + roll + smooth(170, 760, d)*(30 + 390*ridged(x*.0026f+5, z*.0026f, 6, 71));
            }
            @Override public float[] colour(float x, float z, float h, float steep) {
                float rock = smooth(.34f, .50f, steep + .10f*noise(x*.03f, z*.03f, 5));
                float[] k = mix(new float[]{.70f, .75f, .84f}, new float[]{.24f, .26f, .32f}, rock);
                return new float[]{k[0], k[1], k[2], .22f*(1-rock)};
            }
        };
        north = ground(snow, .6f, 1300, 92, 220);
        for (int i = 0; i < 620; i++) {
            double a = r.nextDouble()*2*Math.PI;
            float d = 22 + 170*r.nextFloat()*r.nextFloat() + 20*r.nextFloat(), x = (float) Math.sin(a)*d, z = (float) -Math.cos(a)*d;
            if (noise(x*.022f, z*.022f, 90) < .42f) continue;
            float h = 5 + 9*r.nextFloat(), y = snow.height(x, z), turn = r.nextFloat()*6;
            for (int layer = 0; layer < 4; layer++) {
                float base = y + h*(.10f + .21f*layer), tip = base + h*(.36f - .02f*layer), w = h*.20f*(1 - .21f*layer);
                for (int s = 0; s < 7; s++) {
                    double b = turn + s*2*Math.PI/7, e = turn + (s+1)*2*Math.PI/7;
                    float[] dark = {.045f,.085f,.075f,0}, frost = {.52f,.60f,.66f,0};
                    float bx = (float) Math.cos(b), bz = (float) Math.sin(b), ex = (float) Math.cos(e), ez = (float) Math.sin(e);
                    pines.vert(x+bx*w, base, z+bz*w, dark, bx*.8f, bz*.8f).vert(x+ex*w, base, z+ez*w, dark, ex*.8f, ez*.8f)
                         .vert(x, tip, z, frost, (bx+ex)*.3f, (bz+ez)*.3f);
                }
            }
        }
        north = Mesh.join(north, pines);
        return north;
    }

    private void buildFloors(Random r) {
        deck = new Mesh();
        for (int i = 0; i < 17; i++) {
            float k = .85f + r.nextFloat()*.3f;
            deck.slab(-1.76f + i*.22f, FLOOR + .10f, -.1f, .212f, .05f, 4.2f + r.nextFloat()*.05f, new float[]{.42f*k, .33f*k, .27f*k, .12f});
        }
        deck.build();
        pad = new Mesh();
        for (int i = 0; i < 64; i++) {
            double a = i*Math.PI/32, b = (i+1)*Math.PI/32;
            float[] p = {.20f, .22f, .27f, .5f}, q = {.62f, .68f, .80f, .6f};
            pad.quad(at(a, 0), at(b, 0), at(b, 1.9f), at(a, 1.9f), p, p).quad(at(a, 1.9f), at(b, 1.9f), at(b, 1.95f), at(a, 1.95f), q, q);
        }
        pad.build();
    }

    private static float[] at(double a, float r) { return new float[]{(float) Math.cos(a)*r, FLOOR, (float) Math.sin(a)*r}; }
}
