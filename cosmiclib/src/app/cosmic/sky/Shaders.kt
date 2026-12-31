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
internal const val GLOBE = NOISE + """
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
        if (uRing.y > uRing.x && LR.y != 0.0) {
            float away = -q.y / LR.y;
            if (away > 0.0) body *= 1.0 - 0.6 * ringAt(length((q + LR * away).xz));
        }
        if (uKind < 1.5 || uKind > 3.5) {
            body *= (0.5 + 0.5 * z) * mix(0.025, 1.12, day);
            body += uGlow * pow(1.0 - z, 3.0) * day * 0.85;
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
internal const val NEBULA = NOISE + """
uniform float2 uSize;
uniform float2 uCentre;
uniform float uScale;
uniform float uTime;
uniform float3 uBase;
uniform float3 uInner;
uniform float3 uShell;
uniform float3 uOuter;
uniform float uStrength;

half4 main(float2 frag) {
    float2 p = (frag - uCentre) / uScale;
    float3 at = float3(p * 1.5, uTime * 0.035);
    float warp = fbm(at);
    float gas = fbm(float3(p * 2.3 + (warp - 0.5) * 1.9, uTime * 0.05 + 4.0));
    float fine = fbm(float3(p * 6.5 + warp * 2.0, 8.0));
    float d = length(p * float2(1.0, 0.8)) + (gas - 0.5) * 0.5;
    float shell = hump((d - 0.94) / 0.24) * (0.55 + 0.75 * fine);
    float inner = (1.0 - smoothstep(0.1, 1.0, d)) * (0.35 + 0.65 * gas);
    float outer = smoothstep(0.9, 1.5, d) * (1.0 - smoothstep(1.5, 3.4, d)) * smoothstep(0.4, 0.72, warp * 0.6 + fine * 0.4);
    float3 col = uBase;
    col = mix(col, uInner, clamp(inner * 0.72 * uStrength, 0.0, 1.0));
    col = mix(col, uOuter, clamp(outer * 0.75 * uStrength, 0.0, 1.0));
    col = mix(col, uShell, clamp(shell * 0.72 * uStrength, 0.0, 1.0));
    float dust = smoothstep(0.52, 0.74, fbm(float3(p * 2.9 + 17.0, 2.0)));
    col = mix(col, uBase, dust * 0.5);
    return half4(half3(col), 1.0);
}
"""

/**
 * A ring nebula with the star that made it in the middle: gas streams away from it in strands, pale where it begins and
 * darker further out, and what is inside glows. Opaque.
 */
internal const val RING = NOISE + """
uniform float2 uSize;
uniform float2 uCentre;
uniform float uScale;
uniform float uTime;
uniform float3 uBase;
uniform float3 uInner;
uniform float3 uShell;
uniform float3 uOuter;

// Strands: the middle of a noise drawn as a bright line, large ones with smaller ones on them.
float strands(float3 p) {
    float v = 0.0;
    float a = 0.55;
    for (int i = 0; i < 4; i++) {
        float n = 1.0 - abs(2.0 * noise(p) - 1.0);
        v += a * n * n;
        p = p * 2.07 + float3(3.1, 7.7, 1.3);
        a *= 0.5;
    }
    return v;
}

half4 main(float2 frag) {
    float2 p = (frag - uCentre) / uScale * float2(1.0, 0.82);
    float slow = uTime * 0.012;
    float2 bend = float2(fbm(float3(p * 1.1, slow)), fbm(float3(p * 1.1 + 9.0, slow + 5.0))) - 0.47;
    float2 q = p + bend * 0.75;
    float r = max(length(q), 0.02);
    float2 u = q / r;
    // Gas streams away from the star in the middle, so its strands are long outwards and thin across.
    float stream = strands(float3(u * 3.4 + bend * 1.6, log(r) * 1.3 - slow));
    float veil = strands(float3(q * 1.5 + bend, slow + 2.0));
    float d = r + (stream - 0.45) * 0.34;
    float3 pale = mix(uShell, float3(1.0, 0.89, 0.70), 0.66);
    float heart = 1.0 - smoothstep(0.62, 1.02, d);
    float rim = hump((d - 0.98) / 0.17);
    float shell = hump((d - 1.24) / 0.27);
    float far = smoothstep(1.15, 1.45, d) * (1.0 - smoothstep(1.5, 2.5, d));
    float3 col = uBase;
    col = mix(col, uOuter, far * smoothstep(0.35, 0.8, stream) * 0.45);
    col = mix(col, uShell * 0.72, clamp(far * (0.12 + 0.9 * stream * stream), 0.0, 1.0) * 0.75);
    col = mix(col, uShell * float3(1.0, 0.88, 0.92), clamp(shell * (0.18 + 0.95 * stream), 0.0, 1.0) * 0.85);
    col = mix(col, uInner, clamp(heart * (0.26 + 0.30 * smoothstep(0.0, 0.9, r) + 0.42 * veil), 0.0, 1.0));
    col = mix(col, pale, clamp(rim * (0.14 + 1.05 * stream), 0.0, 1.0) * 0.86);
    float dust = smoothstep(0.50, 0.72, fbm(float3(q * 2.4 + 17.0, 2.0)));
    col = mix(col, uBase, dust * 0.45 * smoothstep(0.4, 1.0, d));
    return half4(half3(col), 1.0);
}
"""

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

/** A red desert in layers. Each layer is a day; [uDig] counts the days already pulled down. Opaque. Lengths are parts of the width. */
internal const val DUNES = NOISE + """
uniform float2 uSize;
uniform float uDig;
uniform float uDay;
uniform float uPage;
uniform float uZoom;
uniform float uTime;
uniform float3 uTint;

float crest(float j) {
    float back = 1.54 - 0.475 * (1.0 - exp(-0.47 * max(j, 0.0))) * (1.0 - 0.75 * clamp(uPage, 0.0, 1.0));
    return back + max(-j, 0.0) * 0.8 + 0.16 * clamp(uPage, 0.0, 1.0);
}
half4 main(float2 frag) {
    float2 p = frag / uSize.x;
    p = (p - float2(0.5, 1.08)) / uZoom + float2(0.5, 1.08);
    float t = clamp(p.y / 1.2, 0.0, 1.0);
    float3 col = mix(mix(float3(0.05, 0.035, 0.06), float3(0.3, 0.16, 0.16), t * t), mix(float3(0.5, 0.33, 0.25), float3(0.88, 0.69, 0.5), t), uDay);
    // On Mars the glow round a low sun is blue.
    float2 sun = p - float2(0.74, 0.98 - 0.42 * uDay);
    float s = length(sun);
    col = mix(col, float3(0.5, 0.68, 0.86), 0.62 * exp(-s * 4.2) * (0.35 + 0.65 * uDay));
    col += float3(0.95, 0.97, 1.0) * smoothstep(0.034, 0.028, s) * smoothstep(0.02, 0.2, uDay);
    float3 haze = mix(float3(0.36, 0.19, 0.17), float3(0.8, 0.53, 0.37), uDay);
    float3 land = mix(float3(0.17, 0.065, 0.055), float3(0.47, 0.17, 0.1), uDay);
    for (int i = 5; i >= 0; i--) {
        float k = float(i);
        float j = k - uDig;
        if (j > -1.3) {
            float x = p.x + uPage * 0.12 / (1.0 + max(j, 0.0));
            float grow = 1.0 / (1.0 + 0.28 * max(j, 0.0));
            float hill = noise(float3(x * 1.7 / grow + k * 9.7, k * 3.1, 0.5)) * 0.72 + noise(float3(x * 4.9 / grow + k * 4.3, k, 2.0)) * 0.22 + noise(float3(x * 17.0, k, 5.0)) * 0.035;
            float y = p.y - crest(j) - (0.5 - hill) * 0.15 * grow;
            float on = smoothstep(0.0, 0.0035, y);
            float3 c = mix(land, haze, clamp(1.0 - exp(-0.55 * max(j, 0.0)), 0.0, 0.9));
            float ripple = noise(float3(x * 7.0, (y - 0.05 * noise(float3(x * 5.0, 1.0, k))) * 85.0 * (0.4 + grow), k));
            c *= 0.86 + 0.3 * ripple * (1.0 - smoothstep(0.0, 0.5, y));
            c += uTint * hump(y / 0.012) * (0.19 + 0.11 * uDay);
            c *= 1.0 - 0.5 * smoothstep(0.02, 0.62, y);
            col = mix(col, c, on);
        }
    }
    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""
