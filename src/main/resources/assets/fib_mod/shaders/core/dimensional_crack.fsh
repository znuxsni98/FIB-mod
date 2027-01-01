#version 150

// 维度裂缝（重做版）：
// 1) 不规则锯齿空间裂痕：沿折线中轴撕开的上下尖锐主裂口 + 多条辐射状细碎分支裂纹，彻底去除规整椭圆感；
// 2) 深空多视差虚空内核：双层无缝深空星云 + 3 层程序化亚像素锐利星点（贴脸观察永不糊、无贴图感）；
// 3) 高压虚空电弧与边界：白紫炽热切口 + 紫红/靛蓝空间畸变晕 + 沿裂口跳跃闪烁的锯齿电弧。

uniform sampler2D Sampler0;      // 无缝深空星云（已启用双线性过滤）
uniform sampler2D Sampler1;      // 水波纹/空间畸变遮罩
uniform sampler2D Sampler2;      // 闪电纹理细节

uniform float CrackTime;         // tick
uniform float CrackParU;         // 视差偏移
uniform float CrackParV;
uniform float CrackScaleU;       // 星空平面映射系数
uniform float CrackScaleV;
uniform float CrackAlpha;        // 开启动画的整体淡入
uniform float CrackMode;         // 0 = 实心深空内部（写深度），1 = 裂边/分支裂纹/电弧（透明层）

in vec4 vertexColor;
in vec2 crackCoord;

out vec4 fragColor;

const float PI  = 3.14159265359;
const float TAU = 6.28318530718;

// 虚空撕裂配色
const vec3 RIM_HOT     = vec3(0.96, 0.94, 1.00);  // 白热电弧芯
const vec3 RIM_CYAN    = vec3(0.55, 0.88, 1.00);  // 裂口高频电离蓝白
const vec3 RIM_MID     = vec3(0.66, 0.18, 1.00);  // 虚空电紫主边
const vec3 RIM_OUTER   = vec3(0.28, 0.04, 0.48);  // 深邃紫黑空间畸变晕

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

vec2 hash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
    for (int i = 0; i < 4; i++) {
        v += a * vnoise(p);
        p = rot * p * 2.04 + vec2(17.3, 9.1);
        a *= 0.5;
    }
    return v;
}

// 尖脊噪声：制造锯齿、碎裂玻璃与闪电丝
float ridgedFbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
    for (int i = 0; i < 4; i++) {
        float n = 1.0 - abs(vnoise(p) * 2.0 - 1.0);
        v += a * n * n;
        p = rot * p * 2.15 + vec2(11.7, 23.4);
        a *= 0.5;
    }
    return v;
}

// 线段有符号距离（用于辐射状次级裂纹）
float sdSegment(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 0.0001), 0.0, 1.0);
    return length(pa - ba * h);
}

// 主裂口的折线中轴 X(y)：带尖锐折角与轻微空间脉动
float crackSpineX(float y, float t) {
    float kink = 0.14 * sin(y * 2.15 + 0.45)
               + 0.08 * sin(y * 5.30 - 1.10)
               + 0.045 * (abs(fract(y * 1.45 + 0.25) * 2.0 - 1.0) - 0.5) * 2.0;
    float drift = 0.022 * sin(y * 3.1 - t * 0.045);
    return kink + drift;
}

// 主不规则锯齿裂口有符号距离：< 0 在裂口内部，> 0 在外部
float evalMainCrackDist(vec2 p, float t) {
    float halfLen = 1.24;
    float yn = p.y / halfLen;
    float ay = abs(yn);

    // 上下尖锐撕裂端头（避免 pow(0.0, 0.78) 在严格驱动上产生 NaN）
    float tipBase = max(0.0, 1.0 - ay * ay);
    float tipTaper = tipBase > 1e-5 ? pow(tipBase, 0.78) : 0.0;
    // 非对称鼓肚 + 局部收窄，彻底打破椭圆对称
    float asymBelly = 1.0 + 0.24 * sin(yn * 3.4 + 0.6) - 0.16 * cos(yn * 6.2 - 0.5);

    float sx = crackSpineX(p.y, t);
    float dx = p.x - sx;
    float side = dx >= 0.0 ? 1.0 : -1.0;

    // 锯齿状撕裂边缘扰动（左右两侧独立噪声，呈现碎裂锯齿）
    float jagLow  = (fbm(vec2(p.y * 3.1 + side * 4.7, t * 0.006)) - 0.5) * 2.0;
    float jagHigh = (ridgedFbm(vec2(p.y * 8.5 + side * 9.3, -t * 0.010)) - 0.45) * 2.0;
    float teeth   = (abs(fract(p.y * 4.6 + side * 0.37) * 2.0 - 1.0) - 0.5) * 2.0;

    float halfW = (0.52 * tipTaper * asymBelly)
                + tipTaper * (0.13 * jagLow + 0.11 * jagHigh + 0.045 * teeth);
    halfW = max(halfW, 0.0);

    if (ay <= 1.0) {
        return abs(dx) - halfW;
    } else {
        // 超出上下尖端时的欧氏距离
        float tipY = sign(p.y) * halfLen;
        vec2 tipPos = vec2(crackSpineX(tipY, t), tipY);
        return length(p - tipPos);
    }
}

// 辐射状细碎分支裂纹强度（0..1）
float evalBranchCracks(vec2 p, float t) {
    // 6 条从主裂口折角和上下尖端延伸出的锯齿碎裂枝
    vec2 wp = p + vec2(
        (fbm(p * 4.8 + vec2(1.2, t * 0.004)) - 0.5) * 0.13,
        (fbm(p * 4.8 + vec2(7.9, -t * 0.004)) - 0.5) * 0.13
    );

    float b = 0.0;
    // 右上主枝
    float d1 = sdSegment(wp, vec2(crackSpineX(0.62, t) + 0.24, 0.62), vec2(0.92, 1.06));
    b = max(b, 1.0 - smoothstep(0.006, 0.032, d1));
    // 左上尖裂枝
    float d2 = sdSegment(wp, vec2(crackSpineX(0.84, t) - 0.12, 0.84), vec2(-0.74, 1.24));
    b = max(b, 1.0 - smoothstep(0.005, 0.028, d2));
    // 左中锯齿裂枝
    float d3 = sdSegment(wp, vec2(crackSpineX(-0.08, t) - 0.42, -0.08), vec2(-1.12, -0.34));
    b = max(b, 1.0 - smoothstep(0.006, 0.030, d3));
    // 右下裂枝
    float d4 = sdSegment(wp, vec2(crackSpineX(-0.56, t) + 0.28, -0.56), vec2(1.04, -0.92));
    b = max(b, 1.0 - smoothstep(0.006, 0.032, d4));
    // 顶部延伸尖刺
    float d5 = sdSegment(wp, vec2(crackSpineX(1.22, t), 1.22), vec2(crackSpineX(1.22, t) + 0.16, 1.66));
    b = max(b, 1.0 - smoothstep(0.004, 0.025, d5));
    // 底部延伸尖刺
    float d6 = sdSegment(wp, vec2(crackSpineX(-1.22, t), -1.22), vec2(crackSpineX(-1.22, t) - 0.18, -1.68));
    b = max(b, 1.0 - smoothstep(0.004, 0.025, d6));

    // 随时间微弱明暗呼吸
    float pulse = 0.65 + 0.35 * sin(t * 0.065 + length(p) * 3.0);
    return b * pulse;
}

// 程序化亚像素锐利星点层（贴脸也完全不模糊、无像素块）
vec3 starLayer(vec2 uv, float density, float t, float seedOffset) {
    vec2 g = uv * density;
    vec2 id = floor(g);
    vec2 f = fract(g) - 0.5;

    vec3 col = vec3(0.0);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 offs = vec2(float(x), float(y));
            vec2 cid = id + offs;
            vec2 rnd = hash22(cid + seedOffset);
            // 仅约 28% 的网格生成星点，保持宇宙空旷深邃感
            if (rnd.x > 0.28) continue;

            vec2 starPos = offs + (rnd - 0.5) * 0.72;
            vec2 diff = f - starPos;
            float dist = length(diff);

            float size = mix(0.014, 0.055, pow(max(rnd.y, 1e-5), 2.2));
            float core = exp(-dist * dist / max(size * size * 0.35, 0.00005));

            // 亮星附带细微星芒十字衍射
            float glint = 0.0;
            if (rnd.y > 0.78) {
                float spikeX = exp(-abs(diff.y) * 55.0) * exp(-abs(diff.x) * 7.5);
                float spikeY = exp(-abs(diff.x) * 55.0) * exp(-abs(diff.y) * 7.5);
                glint = (spikeX + spikeY) * 0.55;
            }

            float twinkle = 0.68 + 0.32 * sin(t * (0.045 + rnd.x * 0.14) + rnd.y * 42.0);
            float lum = (core + glint) * twinkle * mix(0.45, 1.35, rnd.y);

            // 真实星体色温：蓝白 / 淡紫 / 暖白 / 冰青
            float temp = hash11(rnd.x * 91.7 + rnd.y * 37.3);
            vec3 starCol = temp < 0.35 ? vec3(0.72, 0.86, 1.00)
                         : temp < 0.68 ? vec3(0.96, 0.96, 1.00)
                         : temp < 0.86 ? vec3(0.88, 0.72, 1.00)
                                       : vec3(1.00, 0.88, 0.72);
            col += starCol * lum;
        }
    }
    return col;
}

void main() {
    vec2 p = crackCoord;
    if (abs(p.x) > 2.05 || abs(p.y) > 2.05) {
        discard;
    }

    float t = CrackTime;
    float d = evalMainCrackDist(p, t);

    // ================= 第一遍：深空虚空内核（写深度） =================
    if (CrackMode < 0.5) {
        float mask = 1.0 - smoothstep(-0.010, 0.014, d);
        if (mask < 0.004) {
            discard;
        }

        // 靠近锯齿边缘的轻微引力透镜扭曲（避免 normalize 零向量 NaN）
        float edgePull = smoothstep(-0.26, 0.0, d);
        vec2 lensOffset = (p / max(length(p), 1e-4)) * edgePull * 0.035;

        vec2 baseUV = vec2(p.x, -p.y) * vec2(CrackScaleU, CrackScaleV) + lensOffset;
        vec2 par = vec2(CrackParU, CrackParV);

        // 双层不同视差深度的无缝深空星云（直接依赖 GL_REPEAT，避免 fract 引发偏导数接缝）
        vec2 uvFar = vec2(0.5) + baseUV * 0.82 + par * 0.50;
        vec2 uvMid = vec2(0.23, 0.71) + baseUV * 1.18 + par * 1.05 + vec2(t * 0.00008, -t * 0.00005);

        vec3 nebFar = texture(Sampler0, uvFar).rgb;
        vec3 nebMid = texture(Sampler0, uvMid).rgb;
        vec3 space = nebFar * 0.85 + nebMid * vec3(0.70, 0.78, 1.12) * 0.55;

        // 3 层程序化亚像素星点（深 / 中 / 近 三级视差，贴近观看极度锐利）
        space += starLayer(baseUV + par * 0.45, 7.5,  t, 1.3) * 0.55;
        space += starLayer(baseUV + par * 1.10, 12.0, t, 7.9) * 0.85;
        space += starLayer(baseUV + par * 1.95, 17.5, t, 19.4) * 1.05;

        // 深渊纵深暗角：中心最深邃通透，紧贴撕裂口处泛起一丝冷紫电离反光
        float depthVignette = mix(1.18, 0.58, smoothstep(-0.48, -0.02, d));
        space *= depthVignette;
        float innerEdgeGlow = smoothstep(-0.085, 0.0, d);
        space += mix(RIM_MID, RIM_CYAN, 0.45) * innerEdgeGlow * 0.42;

        fragColor = vec4(clamp(space, 0.0, 1.0), clamp(mask * CrackAlpha * vertexColor.a, 0.0, 1.0));
        return;
    }

    // ================= 第二遍：锯齿裂边 / 分支裂纹 / 虚空电弧（透明层） =================
    vec3 col = vec3(0.0);
    float alpha = 0.0;

    // 1) 三层锯齿裂口边缘
    float ad = abs(d);
    float rimCore = 1.0 - smoothstep(0.006, 0.024, ad);
    float rimMid  = 1.0 - smoothstep(0.018, 0.068, ad);
    float rimAura = 1.0 - smoothstep(0.045, 0.240, max(d, 0.0));

    // 边缘能量沿纵轴缓慢流动（仅在边缘有效区间内计算噪声）
    float rimFlow = rimMid > 0.001
            ? (0.78 + 0.22 * sin(p.y * 8.0 - t * 0.12 + fbm(p * 4.0) * 4.0))
            : 1.0;
    col += RIM_OUTER * rimAura * 0.65
         + RIM_MID   * rimMid  * 1.15 * rimFlow
         + mix(RIM_HOT, RIM_CYAN, 0.35) * rimCore * 1.15;
    alpha = max(alpha, max(rimCore * 0.98, max(rimMid * 0.88, rimAura * 0.42)));

    // 2) 辐射状细碎分支裂纹（只在裂口外/边缘且包围盒内计算）
    if (d > -0.04 && abs(p.x) < 1.35 && abs(p.y) < 1.85) {
        float branches = evalBranchCracks(p, t) * smoothstep(-0.03, 0.03, d);
        col += mix(RIM_MID, RIM_HOT, branches) * branches * 1.15;
        alpha = max(alpha, branches * 0.92);
    }

    // 3) 高压动态电弧：沿锯齿轮廓跳动 + 跨过上下窄裂口放电
    float arcRegion = (1.0 - smoothstep(0.0, 0.42, ad)) * smoothstep(1.65, 1.10, abs(p.y));
    float arcs = 0.0;
    if (arcRegion > 0.001) {
        float arcNoise1 = abs(fbm(vec2(p.x * 4.5 + t * 0.08, p.y * 4.5 - t * 0.11)) * 2.0 - 1.0);
        float arcNoise2 = abs(fbm(vec2(p.x * 7.2 - t * 0.13, p.y * 6.8 + t * 0.09)) * 2.0 - 1.0);
        float f1 = max(0.0, 1.0 - arcNoise1 * 2.4);
        float f1_2 = f1 * f1;
        float f1_4 = f1_2 * f1_2;
        float filament1 = f1_4 * f1_4 * f1;

        float f2 = max(0.0, 1.0 - arcNoise2 * 2.6);
        float f2_2 = f2 * f2;
        float f2_4 = f2_2 * f2_2;
        float filament2 = f2_4 * f2_4 * f2_2 * f2;

        // 离散脉冲闪烁：让电弧有真实高压噼啪抽搐感
        float strobe1 = smoothstep(0.35, 0.85, hash11(floor(t * 0.45) + floor(p.y * 2.0) * 13.7));
        float strobe2 = smoothstep(0.42, 0.90, hash11(floor(t * 0.65 + 7.1) - floor(p.x * 2.0) * 19.3));
        arcs += (filament1 * strobe1 * 1.35 + filament2 * strobe2 * 1.15) * arcRegion;
    }

    // 叠加 Sampler2 闪电纹理作为外围细微电丝（UV 限制在 [0,1] 内避免非无缝边缘回绕）
    if (d > -0.03 && d < 0.50) {
        vec2 boltUV = clamp(p * 0.24 + vec2(0.5, 0.5), 0.0, 1.0);
        float boltTex = texture(Sampler2, boltUV).r;
        float boltDetail = smoothstep(0.42, 0.82, boltTex)
                         * smoothstep(0.38, 0.68, fbm(p * 1.1 + vec2(t * 0.014, -t * 0.011)))
                         * (1.0 - smoothstep(0.02, 0.48, max(d, 0.0)))
                         * smoothstep(-0.02, 0.04, d);
        arcs += boltDetail * 0.85;
    }

    if (arcs > 0.001) {
        col += mix(RIM_CYAN, RIM_HOT, clamp(arcs, 0.0, 1.0)) * arcs * 1.25;
        alpha = max(alpha, clamp(arcs * 1.05, 0.0, 1.0));
    }

    // 4) 微弱空间畸变涟漪（沿不规则锯齿距离场向外扩散，无同心圆靶子感）
    if (d > 0.0 && d < 0.72) {
        float warp = (fbm(p * 2.8 + vec2(t * 0.012, -t * 0.009)) - 0.5) * 0.16;
        float rw = d + warp;
        float w = max(0.0, sin(rw * 16.0 - t * 0.085));
        float w2 = w * w;
        float wave = w2 * w2 * w2;
        float ripTex = texture(Sampler1, p * 0.35 + vec2(t * 0.004, -t * 0.006)).r;
        float ripMask = (1.0 - smoothstep(0.05, 0.70, d)) * smoothstep(0.0, 0.06, d);
        float rip = wave * (0.25 + 1.10 * ripTex) * ripMask;
        col += mix(RIM_OUTER, RIM_MID, 0.65) * rip * 0.62;
        alpha = max(alpha, rip * 0.42);
    }

    float outAlpha = clamp(alpha * CrackAlpha * vertexColor.a, 0.0, 1.0);
    if (outAlpha < 0.004) {
        discard;
    }
    fragColor = vec4(clamp(col, 0.0, 1.0), outAlpha);
}
