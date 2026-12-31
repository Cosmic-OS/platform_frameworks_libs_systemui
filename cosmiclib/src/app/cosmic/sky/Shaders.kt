package app.cosmic.sky

/** Smooth random values in three dimensions, so that nothing has a seam when it turns. */
private const val NOISE = """
float hash(float3 p) {
    p = fract(p * 0.3183099 + float3(0.1, 0.2, 0.3));
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}
float noise(float3 x) {
    float3 i = floor(x);
    float3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(mix(hash(i), hash(i + float3(1, 0, 0)), f.x), mix(hash(i + float3(0, 1, 0)), hash(i + float3(1, 1, 0)), f.x), f.y),
        mix(mix(hash(i + float3(0, 0, 1)), hash(i + float3(1, 0, 1)), f.x), mix(hash(i + float3(0, 1, 1)), hash(i + float3(1, 1, 1)), f.x), f.y),
        f.z);
}
// A soft hump around 0. pow() of a negative number is undefined, so this multiplies instead.
float hump(float x) {
    return exp(-x * x);
}
float fbm(float3 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = p * 2.03 + float3(7.1, 3.7, 1.9);
        a *= 0.5;
    }
    return v;
}
"""

/**
 * One body in space: a gas giant, an ice moon, an eclipse, a knot of nebula, an earth or bare rock, with rings
 * if it has them. Drawn on nothing, so it can stand on any background and at any size.
 */
private const val GLOBE_START = """
uniform float2 uCentre;
uniform float uRadius;
uniform float uSpin;
uniform float uTilt;
uniform float uOpen;
uniform float3 uLight;
uniform float uKind;
uniform float3 uA;
uniform float3 uB;
uniform float3 uC;
uniform float3 uGlow;
uniform float2 uRing;
uniform float3 uRingColor;
uniform float uFlare;
uniform float3 uAir;

float ringAt(float d) {
    if (uRing.y <= uRing.x || d < uRing.x || d > uRing.y) return 0.0;
    float t = (d - uRing.x) / (uRing.y - uRing.x);
    float body = smoothstep(0.0, 0.03, t) * (1.0 - smoothstep(0.97, 1.0, t));
    float lanes = 0.5 + 0.5 * noise(float3(d * 26.0, 1.7, 0.3)) * noise(float3(d * 71.0, 4.1, 2.2)) * 1.9;
    float faint = mix(0.25, 1.0, smoothstep(0.12, 0.26, t));
    float gap = 1.0 - 0.93 * smoothstep(0.012, 0.0, abs(t - 0.66) - 0.022);
    float outer = mix(1.0, 0.72, smoothstep(0.66, 0.7, t));
    return clamp(body * lanes * faint * gap * outer, 0.0, 1.0);
}

half4 main(float2 frag) {
    float2 p = (frag - uCentre) / uRadius;
    float ct = cos(uTilt);
    float st = sin(uTilt);
    p = float2(ct * p.x + st * p.y, -st * p.x + ct * p.y);
    float3 L = normalize(float3(ct * uLight.x + st * uLight.y, -st * uLight.x + ct * uLight.y, uLight.z));
    float si = uOpen;
    float ci = sqrt(1.0 - si * si);
    float3 LR = float3(L.x, L.y * ci - L.z * si, L.y * si + L.z * ci);
    float r = length(p);
    float cs = cos(uSpin);
    float sn = sin(uSpin);

    float3 body = float3(0.0);
    float cover = 0.0;
    float lights = 0.0;
    if (r < 1.01) {
        float z = sqrt(max(0.0, 1.0 - r * r));
        float3 n = float3(p, z);
        float3 q = float3(n.x, n.y * ci - n.z * si, n.y * si + n.z * ci);
        float3 s = float3(q.x * cs + q.z * sn, q.y, -q.x * sn + q.z * cs);
        cover = clamp((1.0 - r) * uRadius + 0.5, 0.0, 1.0);
        float day = smoothstep(-0.16, 0.8, dot(n, L));
"""

/** Worlds that are worked out from noise. */
private const val PAINTED = """
        if (uKind < 0.5) {
            float swirl = fbm(s * float3(2.6, 7.0, 2.6));
            float lat = s.y + 0.06 * (swirl - 0.5);
            float band = noise(float3(lat * 8.0, 0.5, 0.2)) * 0.7 + noise(float3(lat * 21.0, 2.5, swirl)) * 0.3;
            body = mix(uA, uB, smoothstep(0.2, 0.8, band));
            body = mix(body, uC, 0.55 * smoothstep(0.52, 0.86, noise(float3(lat * 15.0, 7.0, s.x * 0.9))));
        } else if (uKind < 1.5) {
            // Long cracks that follow great circles, each a thin dark line in a wider stain, as on Europa.
            float plains = fbm(s * 2.3);
            float grain = noise(s * 27.0) * 0.6 + noise(s * 63.0) * 0.4;
            float stain = 0.0;
            float line = 0.0;
            for (int i = 0; i < 11; i++) {
                float k = float(i);
                float3 axis = normalize(float3(hash(float3(k, 1.3, 2.1)), hash(float3(k, 4.7, 1.1)), hash(float3(k, 2.9, 7.3))) - 0.5);
                float off = dot(s, axis) - 0.9 * (hash(float3(k, 8.1, 3.3)) - 0.5) + 0.12 * (noise(s * 2.4 + k * 5.0) - 0.5) + 0.02 * (noise(s * 12.0 + k) - 0.5);
                float along = smoothstep(0.3, 0.6, noise(s * 3.1 + k * 7.0));
                stain += hump(off / 0.03) * along;
                line += hump(off / 0.0045) * (0.35 + 0.65 * along);
            }
            body = mix(uA, uB, smoothstep(0.32, 0.68, plains + 0.16 * (grain - 0.5)));
            body = mix(body, uC, clamp(stain * 0.3 + line * 0.5, 0.0, 0.85));
            body *= 0.94 + 0.12 * grain;
        } else if (uKind < 2.5) {
            body = uA * (0.55 + 0.7 * fbm(s * 2.6));
            day = 1.0;
        } else if (uKind < 3.5) {
            float warp = fbm(s * 1.7 + float3(0.0, uSpin * 0.2, 0.0));
            float gas = fbm(s * 2.1 + warp * 1.6);
            float rim = hump((r - 0.66 + (gas - 0.5) * 0.5) / 0.2);
            body = mix(uA, uB, smoothstep(0.3, 0.7, warp)) * (0.35 + gas) + uC * rim * 0.8;
            cover = smoothstep(1.0, 0.5, r + (0.5 - gas) * 0.75);
            day = 1.0;
        } else if (uKind < 4.5) {
            float land = fbm(s * 1.9 + 3.0) + 0.07 * (noise(s * 21.0) - 0.5) + 0.04 * (noise(s * 52.0) - 0.5);
            float cloud = fbm(s * float3(2.4, 4.4, 2.4) + float3(uSpin * 0.4, 9.0, 0.0)) + 0.13 * (noise(s * float3(15.0, 24.0, 15.0)) - 0.5) + 0.07 * (noise(s * 49.0) - 0.5);
            float ground = smoothstep(0.5, 0.525, land);
            float3 soil = mix(uB, float3(0.62, 0.51, 0.35), smoothstep(0.42, 0.62, fbm(s * 3.1 + 20.0)));
            body = mix(uA * (0.75 + 0.5 * smoothstep(0.4, 0.5, land)), soil, ground);
            float veil = smoothstep(0.52, 0.74, cloud);
            body = mix(body, uC, 0.9 * veil);
            lights = ground * (1.0 - 0.8 * veil) * smoothstep(0.42, 0.66, noise(s * 9.0 + 4.0)) * (smoothstep(0.62, 0.86, noise(s * 58.0)) + 0.5 * smoothstep(0.66, 0.9, noise(s * 117.0)));
        } else {
            // Bare rock: two tones, and dents of two sizes with a bright edge.
            float big = noise(s * 6.5 + 2.0);
            float small = noise(s * 15.0 + 8.0);
            body = mix(uA, uB, smoothstep(0.32, 0.68, fbm(s * 1.6 + 9.0)));
            body = mix(body, uC, 0.6 * smoothstep(0.5, 0.74, fbm(s * 3.4)));
            body *= 1.0 - 0.26 * smoothstep(0.68, 0.74, big) + 0.2 * hump((big - 0.665) / 0.022) - 0.2 * smoothstep(0.7, 0.76, small) + 0.14 * hump((small - 0.68) / 0.025);
            body *= 0.9 + 0.2 * noise(s * 44.0);
        }
"""

private const val GLOBE_END = """
        if (uRing.y > uRing.x && LR.y != 0.0) {
            float away = -q.y / LR.y;
            if (away > 0.0) body *= 1.0 - 0.6 * ringAt(length((q + LR * away).xz));
        }
        if ((uKind < 1.5 || uKind > 3.5) && uKind < 6.5) {
            body *= (0.5 + 0.5 * z) * mix(0.025, 1.12, day);
            body += uGlow * pow(1.0 - z, 3.0) * day * 0.85;
            // By day there is air before what lies in the dark, as before the moon.
            body += uAir * (1.0 - day);
            body += float3(1.0, 0.7, 0.34) * lights * (1.0 - day) * (1.0 - day) * z;
        }
    }

    float3 col = body * cover;
    float a = cover;

    if (uRing.y > uRing.x) {
        float back = p.y / si;
        float d = length(float2(p.x, back));
        float ring = ringAt(d);
        if (ring > 0.0) {
            float3 at = float3(p.x, 0.0, back);
            float along = dot(at, LR);
            float shade = 1.0;
            if (along < 0.0) shade = mix(0.06, 1.0, smoothstep(0.96, 1.04, length(at - LR * along)));
            float ang = noise(float3(at.x * cs + at.z * sn, -at.x * sn + at.z * cs, d) * 5.0);
            float3 lit = uRingColor * (0.72 + 0.5 * ang) * shade;
            float ra = ring * 0.92;
            if (back > 0.0) {
                col = lit * ra + col * (1.0 - ra);
                a = ra + a * (1.0 - ra);
            } else {
                col = col + lit * ra * (1.0 - a);
                a = a + ra * (1.0 - a);
            }
        }
    }

    if (r > 0.985) {
        float2 dir = p / r;
        if (uKind > 1.5 && uKind < 2.5) {
            float rays = fbm(float3(dir * 2.4, uSpin * 0.12)) * 0.6 + noise(float3(dir * 9.0, uSpin * 0.2)) * 0.4;
            float corona = exp(-max(r - 1.0, 0.0) * (6.2 - 5.4 * rays) / uFlare) * smoothstep(0.985, 1.004, r);
            col += uGlow * corona * 0.95 + uC * pow(corona, 5.0) * 0.8;
            a = max(a, corona * 0.9);
        } else if (uKind > 6.5) {
            float far = r - 1.0;
            float blaze = (exp(-far * 14.0) * 0.8 + exp(-far * 3.6) * 0.34) * smoothstep(0.985, 1.0, r) * smoothstep(1.6, 0.6, far);
            col += uGlow * blaze * (1.0 - a);
            a = max(a, blaze * 0.7);
        } else if (uKind < 1.5 || uKind > 3.5) {
            float halo = exp(-(r - 1.0) * 15.0) * smoothstep(-0.35, 0.7, dot(float3(dir, 0.0), L)) * smoothstep(0.985, 1.0, r);
            col += uGlow * halo * 0.6 * (1.0 - a);
            a = max(a, halo * 0.5);
        }
    }
    if (uKind > 1.5 && uKind < 2.5) {
        float2 bead = normalize(L.xy);
        float2 off = p - bead;
        float far = length(off);
        float across = abs(dot(off, float2(-bead.y, bead.x)));
        float spark = exp(-far * 15.0) * 1.5 + exp(-far * 3.6) * 0.3 + exp(-across * 34.0 - far * 2.1) * 0.35;
        col += uC * spark;
        a = max(a, clamp(spark, 0.0, 1.0));
    }
    col = clamp(col, 0.0, 1.0);
    a = clamp(max(a, max(col.r, max(col.g, col.b))), 0.0, 1.0);
    return half4(half3(col), half(a));
}
"""

/** From inside a ring nebula: a soft shell of gas around [uCentre], drifting. Opaque. */
/** Worlds with the ground of a real one: how bright it is, how high it lies, and what else there is. Their colours are the globe's. */
private const val MAP = """
uniform shader uMap;
uniform float2 uMapSize;

float3 mapAt(float2 uv) {
    return float3(uMap.eval(float2(uv.x, clamp(uv.y, 0.5, uMapSize.y - 0.5))).rgb);
}
"""

private const val MAPPED = """
        float2 uv = float2(atan(s.x, s.z) / 6.2831853 + 0.5, asin(clamp(s.y, -1.0, 1.0)) / 3.14159265 + 0.5) * uMapSize;
        float3 m = mapAt(uv);
        if (uKind > 0.5 && uKind < 6.5) {
            // What is high catches the light, and what lies behind it does not.
            float across = max(length(s.xz), 0.15);
            float e = max(uMapSize.x / (6.2831853 * uRadius), 1.0);
            float2 rise = float2(mapAt(uv + float2(e, 0.0)).g - mapAt(uv - float2(e, 0.0)).g, mapAt(uv + float2(0.0, e)).g - mapAt(uv - float2(0.0, e)).g);
            rise *= uMapSize.x / (12.566371 * e) * float2(1.0 / across, 1.0);
            float high = uKind < 1.5 ? -0.0035 : (uKind < 4.5 ? 0.016 : 0.03);
            float3 east = float3(s.z, 0.0, -s.x) / across;
            float3 south = float3(-s.y * s.x, across * across, -s.y * s.z) / across;
            float3 face = normalize(s - high * (rise.x * east + rise.y * south));
            day = smoothstep(-0.16, 0.8, dot(face, float3(LR.x * cs + LR.z * sn, LR.y, -LR.x * sn + LR.z * cs)));
        }
        // Seen from near there is more than the map holds.
        float grain = uMap.eval(uv * 3.0 + 11.0).b;
        if (uKind < 0.5) {
            float t = clamp(m.r + (grain - 0.5) * 0.12, 0.0, 1.0);
            body = mix(uB * 0.92, uA, smoothstep(0.02, 0.5, t));
            body = mix(body, uC, 0.95 * smoothstep(0.46, 1.0, t));
        } else if (uKind < 1.5) {
            body = mix(uB, uA, smoothstep(0.1, 0.75, m.r)) * (0.93 + 0.12 * grain);
            body = mix(body, uC, clamp(m.g * 0.82, 0.0, 0.85));
        } else if (uKind < 4.5) {
            float ground = smoothstep(0.55, 0.575, m.b);
            float3 soil = mix(uB, float3(0.62, 0.51, 0.35), smoothstep(0.35, 0.75, grain * 0.6 + abs(s.y) * 0.3 + 0.1));
            body = mix(uA * (0.7 + 0.6 * smoothstep(0.4, 0.55, m.b)), soil, ground);
            float veil = clamp(m.r * 1.15, 0.0, 1.0);
            body = mix(body, uC, 0.95 * veil);
            lights = ground * (1.0 - 0.8 * veil) * smoothstep(0.42, 0.66, noise(s * 9.0 + 4.0)) * (smoothstep(0.62, 0.86, noise(s * 58.0)) + 0.5 * smoothstep(0.66, 0.9, noise(s * 117.0)));
        } else if (uKind < 5.5) {
            body = mix(uB, uA, smoothstep(0.12, 0.42, m.r));
            body = mix(body, uC, 0.75 * smoothstep(0.42, 0.85, m.r)) * (0.82 + 0.36 * grain);
        } else {
            // A sun: threads that glow, pools that are cooler, and a rim that is seen through more of it.
            float heat = m.r * (0.8 + 0.4 * grain);
            body = mix(uGlow * float3(0.16, 0.10, 0.09), uGlow * float3(1.0, 0.72, 0.62), smoothstep(0.1, 0.62, heat));
            body = mix(body, uC, clamp(smoothstep(0.55, 1.0, heat) * 0.7 + m.g * 0.85, 0.0, 1.0));
            body += uGlow * (0.10 + 0.85 * pow(1.0 - z, 2.0));
            day = 1.0;
        }
"""

internal const val GLOBE = NOISE + GLOBE_START + PAINTED + GLOBE_END
internal const val MAPPED_GLOBE = NOISE + MAP + GLOBE_START + MAPPED + GLOBE_END

/** A black hole: a dark disc, the glowing disc of gas round it, and the far side of that gas bent up over the top. */
internal const val HOLE = NOISE + """
uniform float2 uCentre;
uniform float uRadius;
uniform float uSpin;
uniform float uTilt;
uniform float uOpen;
uniform float3 uA;
uniform float3 uB;

float gas(float d, float angle) {
    float a = angle + uSpin * 5.0 / (d + 0.6);
    float3 at = float3(cos(a) * 2.2, sin(a) * 2.2, d * 5.5);
    return 0.25 + 1.1 * noise(at) * (0.45 + noise(at * 2.7 + 4.0));
}
half4 main(float2 frag) {
    float2 p = (frag - uCentre) / uRadius;
    float ct = cos(uTilt);
    float st = sin(uTilt);
    p = float2(ct * p.x + st * p.y, -st * p.x + ct * p.y);
    float r = length(p);
    float flat_ = p.y / uOpen;
    float d = length(float2(p.x, flat_));
    float turnTo = 1.0 - 0.42 * clamp(p.x / 2.6, -1.0, 1.0);
    float outside = smoothstep(0.98, 1.03, r);

    // The far side, bent over the top and, fainter, under the bottom.
    float up = smoothstep(0.5, -0.7, p.y);
    float arch = smoothstep(1.03, 1.14, r) * (1.0 - smoothstep(1.2, 1.55 + 0.75 * up, r)) * (0.28 + 0.9 * up);
    float glow = arch * gas(r * 1.6, atan(p.y, p.x)) * turnTo;
    glow += hump((r - 1.045) / 0.022) * 0.85 * turnTo;
    glow += outside * 0.17 * exp(-(r - 1.0) * 1.1);
    float heat = clamp(1.7 - r * 0.62, 0.0, 1.0);

    // The near side, across the front.
    float ring = smoothstep(1.5, 1.95, d) * (1.0 - smoothstep(2.5, 4.6, d));
    float near = ring * gas(d, atan(flat_, p.x)) * turnTo * (p.y > 0.0 ? 1.0 : outside * 0.75);
    float nearHeat = clamp(1.55 - d * 0.3, 0.0, 1.0);

    float3 col = mix(uB, uA, heat) * glow * 1.15;
    float cover = p.y > 0.0 ? clamp(near * 1.5, 0.0, 1.0) : 0.0;
    col = col * (1.0 - cover * 0.6) + mix(uB, uA, nearHeat) * near * 1.35;
    col = clamp(col, 0.0, 1.0);
    float a = max(1.0 - outside, max(col.r, max(col.g, col.b)));
    return half4(half3(col), half(clamp(a, 0.0, 1.0)));
}
"""
