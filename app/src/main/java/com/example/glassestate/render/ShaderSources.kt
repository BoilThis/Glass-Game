package com.example.glassestate.render

object ShaderSources {

    // =========================================================================
    // 0. REAL-TIME SHADOW DEPTH PASS
    // =========================================================================
    const val SHADOW_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        uniform mat4 uLightMvp;
        void main() {
            gl_Position = uLightMvp * vec4(aPos, 1.0);
        }
    """

    const val SHADOW_FRAGMENT = """#version 300 es
        precision lowp float;
        void main() {
            // Depth written automatically to GL_DEPTH_ATTACHMENT
        }
    """

    // =========================================================================
    // 1. 360° PHOTOREALISTIC SUNLIT UNDERWATER OCEAN SKYBOX DOME
    // =========================================================================
    const val SKY_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 2) in vec2 aUv;
        uniform mat4 uMvp;
        uniform mat4 uModel;
        out vec3 vWorldPos;
        out vec3 vLocalDir;
        out vec2 vUv;
        void main() {
            vec4 world = uModel * vec4(aPos, 1.0);
            vWorldPos = world.xyz;
            vLocalDir = normalize(aPos);
            vUv = aUv;
            gl_Position = uMvp * vec4(aPos, 1.0);
        }
    """

    const val SKY_FRAGMENT = """#version 300 es
        precision highp float;
        precision highp int;

        in vec3 vWorldPos;
        in vec3 vLocalDir;
        in vec2 vUv;

        uniform sampler2D uCausticTex;
        uniform float uTime;
        uniform float uClipPlaneY;
        uniform float uOutputSrgb;

        out vec4 fragColor;

        void main() {
            if (uClipPlaneY > -50.0 && vWorldPos.y < uClipPlaneY) discard;

            vec3 dir = normalize(vLocalDir);
            vec3 sunDir = normalize(vec3(0.32, 0.90, 0.28));

            // Hyper-Vibrant Sunlit Tropical Reef 3D Ocean Depth Scatter (zero static photo, zero seams!)
            vec3 abyssCol   = vec3(0.008, 0.085, 0.165); // Rich cobalt-teal trench below
            vec3 lowerMid   = vec3(0.018, 0.245, 0.365); // Luminous tropical reef midwater
            vec3 horizonCol = vec3(0.055, 0.520, 0.625); // Vibrant sunlit Caribbean turquoise horizon
            vec3 upperWater = vec3(0.165, 0.790, 0.855); // Radiant shallow aqua-emerald overhead
            vec3 snellCore  = vec3(0.920, 1.080, 1.020); // Warm golden-aqua daylight refracting through surface

            vec3 col = mix(abyssCol, lowerMid, smoothstep(-0.72, -0.18, dir.y));
            col = mix(col, horizonCol, smoothstep(-0.22, 0.16, dir.y));
            col = mix(col, upperWater, smoothstep(0.14, 0.62, dir.y));

            // Overhead Snell's Window solar scatter glow (warm tropical sunlight refracting into turquoise water)
            float sunAlign = max(dot(dir, sunDir), 0.0);
            float snellMask = smoothstep(0.54, 0.92, dir.y);
            col = mix(col, snellCore, snellMask * 0.72);
            col += vec3(0.75, 0.96, 0.80) * pow(sunAlign, 4.2) * (0.34 + snellMask * 0.60);

            // Seam-free 3D Volumetric Sunbeams / God-Ray Curtains projected orthogonal to sunDir!
            vec3 sunU = normalize(cross(vec3(0.0, 0.0, 1.0), sunDir));
            vec3 sunV = cross(sunDir, sunU);
            float projDenom = max(dir.y + 0.78, 0.36);
            vec2 rayPlane = vec2(dot(dir, sunU), dot(dir, sunV)) / projDenom;

            float c1 = texture(uCausticTex, rayPlane * 0.44 + vec2(uTime * 0.018, -uTime * 0.014)).r;
            float c2 = texture(uCausticTex, rayPlane * 0.78 + vec2(-uTime * 0.022, uTime * 0.017) + vec2(0.37, 0.61)).g;
            float c3 = texture(uCausticTex, rayPlane * 0.24 + vec2(uTime * 0.009, uTime * 0.011)).b;

            float rayCurtain = pow(clamp(c1 * 0.56 + c2 * 0.44, 0.0, 1.0), 1.95);
            float softShaft  = smoothstep(0.26, 0.86, c3) * 0.62;
            float rayHeightMask = smoothstep(-0.28, 0.22, dir.y) * (1.0 - smoothstep(0.76, 0.98, dir.y) * 0.30);
            float raySunBias = 0.46 + 0.54 * pow(sunAlign, 1.5);
            vec3 sunbeamTint = mix(vec3(0.16, 0.82, 0.88), vec3(0.86, 1.06, 0.94), smoothstep(0.05, 0.68, dir.y));
            col += sunbeamTint * (rayCurtain * 0.48 + softShaft * 0.22) * rayHeightMask * raySunBias;

            // Radiant sunlit water-surface caustic shimmer inside the overhead Snell cone
            float topCaustic = pow(clamp(c1 * c2 * 2.4, 0.0, 1.0), 1.5) * snellMask;
            col += vec3(0.62, 1.02, 0.96) * topCaustic * 0.44;

            // Subtle distant oceanic water-layer depth variation
            float midNoise = texture(uCausticTex, vec2(dir.x * 0.35 + dir.z * 0.25, dir.y * 0.45) + vec2(uTime * 0.008, -uTime * 0.005)).b;
            col *= (0.94 + midNoise * 0.12);

            if (uOutputSrgb > 0.5) {
                vec3 m = col / (col + vec3(1.0));
                fragColor = vec4(pow(m, vec3(1.0 / 2.2)), 1.0);
            } else {
                fragColor = vec4(col, 1.0);
            }
        }
    """

    // =========================================================================
    // 2. LINEAR COOK-TORRANCE PBR + REAL-TIME PCF SHADOWS + PLANAR REFLECTIONS
    // =========================================================================
    const val OPAQUE_VERTEX = """#version 300 es
        precision highp float;
        precision highp int;

        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;

        uniform mat4 uMvp;
        uniform mat4 uModel;
        uniform mat3 uNormalMat;
        uniform mat4 uLightSpaceMatrix;
        uniform float uTime;
        uniform float uAnimMode;    // 0=static, 1=kelp/seagrass sway, 2=fish tail swim, 3=manta wing flap, 4=sea turtle flipper swim
        uniform float uAnimPhase;
        uniform vec4 uBreachPull;   // xyz = active outer breach pos, w = strength

        out vec3 vWorldPos;
        out vec3 vNormal;
        out vec2 vUv;
        out vec4 vClipPos;
        out vec4 vLightSpacePos;

        void main() {
            vec3 localP = aPos;
            if (uAnimMode > 0.5 && uAnimMode < 1.5) {
                // Organic underwater kelp / seagrass / sea-fern / anemone sway rooted at base (vUv.y = 0)
                float swayW = clamp(aUv.y, 0.0, 1.0);
                swayW = swayW * swayW;
                float tWave = uTime * 1.65 + uAnimPhase + localP.y * 2.4;
                localP.x += sin(tWave) * 0.22 * swayW;
                localP.z += cos(tWave * 0.82 + 1.1) * 0.16 * swayW;
            } else if (uAnimMode > 1.5 && uAnimMode < 2.5) {
                // Smooth sinuous reef-fish caudal swim wave along rear body (-Z)
                float tailW = clamp((0.36 - localP.z) / 0.98, 0.0, 1.0);
                float swim = sin(uTime * 11.5 + uAnimPhase - localP.z * 6.5);
                localP.x += swim * 0.14 * tailW * tailW;
            } else if (uAnimMode > 2.5 && uAnimMode < 3.5) {
                // Graceful manta ray sinusoidal pectoral wing flap along |X|
                float span = abs(localP.x);
                float flap = sin(uTime * 2.55 + uAnimPhase - span * 2.1);
                localP.y += flap * 0.24 * span;
            } else if (uAnimMode > 3.5) {
                // Graceful sea turtle figure-eight front-flipper power stroke + gentle rear-flipper steering
                float strokePhase = uTime * 2.85 + uAnimPhase;
                float flipSpan = clamp((abs(localP.x) - 0.24) / 0.66, 0.0, 1.0);
                float frontMask = smoothstep(-0.16, 0.16, localP.z);
                float rearMask = smoothstep(0.02, -0.34, localP.z);
                localP.y += sin(strokePhase - flipSpan * 1.45) * 0.34 * flipSpan * frontMask;
                localP.z += cos(strokePhase - flipSpan * 1.45) * 0.14 * flipSpan * frontMask;
                localP.y += sin(strokePhase + 1.75) * 0.055 * rearMask;
                localP.y += sin(strokePhase - 0.65) * 0.032;
            }

            // Bend exterior kelp & seagrass gently toward nearby active ocean hull breaches!
            if (uAnimMode > 0.5 && uAnimMode < 1.5 && uBreachPull.w > 0.05) {
                vec3 world0 = (uModel * vec4(localP, 1.0)).xyz;
                vec3 toBreach = uBreachPull.xyz - world0;
                float d = length(toBreach);
                if (d > 0.3 && d < 13.0) {
                    float pull = (1.0 - d / 13.0) * clamp(aUv.y, 0.0, 1.0) * uBreachPull.w * 0.95;
                    vec3 worldDelta = (toBreach / d) * pull;
                    localP += inverse(mat3(uModel)) * worldDelta;
                }
            }

            vec4 world = uModel * vec4(localP, 1.0);
            vWorldPos = world.xyz;
            vNormal = normalize(uNormalMat * aNormal);
            vUv = aUv;
            vec4 clip = uMvp * vec4(localP, 1.0);
            vClipPos = clip;
            vLightSpacePos = uLightSpaceMatrix * world;
            gl_Position = clip;
        }
    """

    const val OPAQUE_FRAGMENT = """#version 300 es
        precision highp float;
        precision highp int;

        in vec3 vWorldPos;
        in vec3 vNormal;
        in vec2 vUv;
        in vec4 vClipPos;
        in vec4 vLightSpacePos;

        uniform vec3 uCamPos;
        uniform vec4 uBaseColor;
        uniform float uMetallic;
        uniform float uRoughness;
        uniform float uEmissive;
        uniform float uUseTex;
        uniform float uWorldTexScale;
        uniform float uWaterLevel;
        uniform float uTime;
        uniform vec3 uZoneBoundsMin;
        uniform vec3 uZoneBoundsMax;
        uniform int uLightCount;
        uniform vec3 uLightPos[8];
        uniform vec3 uLightCol[8];
        uniform float uClipPlaneY;
        uniform float uHasShadowMap;
        uniform float uShadowTexelSize;
        uniform float uIsReflectiveFloor;
        uniform float uHasPlanarRefl;
        uniform float uOutputSrgb;
        uniform float uUltraQuality;
        uniform vec4 uSssParams;    // rgb = backlit translucent tint, a = SSS strength
        uniform float uWetSheen;    // 0..1 dynamic wet water-sheen coat (weapon emerging from water)

        uniform sampler2D uAlbedoMap;
        uniform sampler2D uNormalMap;
        uniform samplerCube uEnvMap;
        uniform sampler2D uShadowMap;
        uniform sampler2D uPlanarReflTex;
        uniform sampler2D uCausticTex;

        out vec4 fragColor;

        const float PI = 3.14159265;

        float distributionGGX(float NdotH, float rough) {
            float a = rough * rough;
            float a2 = a * a;
            float denom = (NdotH * NdotH * (a2 - 1.0) + 1.0);
            return a2 / max(PI * denom * denom, 0.0008);
        }

        float geometrySmith(float NdotV, float NdotL, float rough) {
            float k = (rough + 1.0);
            k = (k * k) * 0.125;
            float gv = NdotV / (NdotV * (1.0 - k) + k);
            float gl = NdotL / (NdotL * (1.0 - k) + k);
            return gv * gl;
        }

        vec3 fresnelSchlick(float cosTheta, vec3 F0) {
            return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
        }

        // Rotated Poisson-Disk Soft PCF Shadows (eliminates 3x3 grid banding on white marble floors!)
        float computeShadowFactor(vec4 lightPos, float NdotL) {
            if (uHasShadowMap < 0.5) return 1.0;
            vec3 proj = lightPos.xyz / max(lightPos.w, 0.0001);
            proj = proj * 0.5 + 0.5;
            if (proj.x < 0.02 || proj.x > 0.98 || proj.y < 0.02 || proj.y > 0.98 || proj.z > 0.999) {
                return 1.0;
            }
            float bias = max(0.0028 * (1.0 - NdotL), 0.0010);
            float igNoise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
            float ang = igNoise * 6.2831853;
            float ca = cos(ang);
            float sa = sin(ang);
            mat2 rot = mat2(ca, -sa, sa, ca);
            float radius = uShadowTexelSize * 2.15;

            const vec2 poisson9[9] = vec2[9](
                vec2(-0.613, 0.617), vec2(0.170, -0.040), vec2(-0.299, -0.791),
                vec2(0.645, 0.532),  vec2(-0.481, -0.159), vec2(0.463, -0.616),
                vec2(-0.816, 0.072), vec2(0.833, -0.079), vec2(0.036, 0.875)
            );
            int taps = (uUltraQuality > 0.5) ? 9 : 5;
            float shadow = 0.0;
            for (int i = 0; i < 9; i++) {
                if (i >= taps) break;
                vec2 offset = (rot * poisson9[i]) * radius;
                float closest = texture(uShadowMap, proj.xy + offset).r;
                shadow += (proj.z - bias <= closest) ? 1.0 : 0.0;
            }
            return shadow / float(taps);
        }

        void main() {
            if (uClipPlaneY > -50.0 && vWorldPos.y < uClipPlaneY) discard;

            vec3 Ngeom = normalize(vNormal);
            vec3 V = normalize(uCamPos - vWorldPos);

            // Linearize sRGB base color & smooth-blended triplanar PBR textures (zero projection seams on organic rocks!)
            vec3 albedo = pow(clamp(uBaseColor.rgb, 0.0, 1.0), vec3(2.2));
            float rough = uRoughness;
            vec3 N = Ngeom;

            if (uUseTex > 0.5) {
                if (uWorldTexScale > 0.001) {
                    vec3 blendW = pow(abs(Ngeom), vec3(5.0));
                    blendW /= max(blendW.x + blendW.y + blendW.z, 0.0001);

                    vec4 texAccum = vec4(0.0);
                    vec3 normAccum = vec3(0.0);

                    if (blendW.y > 0.02) {
                        vec2 uvY = vWorldPos.xz * uWorldTexScale;
                        texAccum += texture(uAlbedoMap, uvY) * blendW.y;
                        vec3 mnY = texture(uNormalMap, uvY).xyz * 2.0 - 1.0;
                        mnY.xy *= 0.82;
                        normAccum += (vec3(1.0, 0.0, 0.0) * mnY.x + vec3(0.0, 0.0, 1.0) * mnY.y + Ngeom * mnY.z) * blendW.y;
                    }
                    if (blendW.x > 0.02) {
                        vec2 uvX = vec2(vWorldPos.z, vWorldPos.y) * uWorldTexScale;
                        texAccum += texture(uAlbedoMap, uvX) * blendW.x;
                        vec3 mnX = texture(uNormalMap, uvX).xyz * 2.0 - 1.0;
                        mnX.xy *= 0.82;
                        normAccum += (vec3(0.0, 0.0, 1.0) * mnX.x + vec3(0.0, 1.0, 0.0) * mnX.y + Ngeom * mnX.z) * blendW.x;
                    }
                    if (blendW.z > 0.02) {
                        vec2 uvZ = vec2(vWorldPos.x, vWorldPos.y) * uWorldTexScale;
                        texAccum += texture(uAlbedoMap, uvZ) * blendW.z;
                        vec3 mnZ = texture(uNormalMap, uvZ).xyz * 2.0 - 1.0;
                        mnZ.xy *= 0.82;
                        normAccum += (vec3(1.0, 0.0, 0.0) * mnZ.x + vec3(0.0, 1.0, 0.0) * mnZ.y + Ngeom * mnZ.z) * blendW.z;
                    }

                    albedo *= pow(clamp(texAccum.rgb, 0.001, 1.0), vec3(2.2));
                    rough = clamp(mix(uRoughness, texAccum.a, 0.78), 0.06, 0.94);
                    N = normalize(normAccum);
                } else {
                    vec3 upRef = abs(Ngeom.y) < 0.92 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
                    vec3 T = normalize(cross(upRef, Ngeom));
                    vec3 B = cross(Ngeom, T);
                    vec4 texA = texture(uAlbedoMap, vUv);
                    albedo *= pow(clamp(texA.rgb, 0.001, 1.0), vec3(2.2));
                    rough = clamp(mix(uRoughness, texA.a, 0.78), 0.06, 0.94);
                    vec3 mapN = texture(uNormalMap, vUv).xyz * 2.0 - 1.0;
                    mapN.xy *= 0.85;
                    N = normalize(T * mapN.x + B * mapN.y + Ngeom * mapN.z);
                }
            }

            // Physical capillary wetness band (+0.38m above waterline & submerged) + dynamic weapon wet sheen!
            float wetBand = (uWaterLevel > -0.15) ? (1.0 - smoothstep(-0.04, 0.38, vWorldPos.y - uWaterLevel)) : 0.0;
            float totalWet = max(wetBand, clamp(uWetSheen, 0.0, 1.0));
            if (totalWet > 0.01) {
                albedo *= mix(1.0, 0.62, totalWet * (1.0 - uMetallic * 0.65));
                rough = mix(rough, 0.055, totalWet * 0.86);
            }

            // Pure emissive architectural light strips, chandeliers, cryo cores, and optics
            if (uEmissive > 0.75) {
                vec3 emLin = pow(clamp(uBaseColor.rgb, 0.0, 1.0), vec3(1.8)) * (1.2 + uEmissive * 1.4);
                if (uOutputSrgb > 0.5) {
                    vec3 m = emLin / (emLin + vec3(1.0));
                    fragColor = vec4(pow(m, vec3(1.0 / 2.2)), uBaseColor.a);
                } else {
                    fragColor = vec4(emLin, uBaseColor.a);
                }
                return;
            }

            // Crisp architectural room-corner & floor-junction contact AO
            float ao = 1.0;
            if (uWorldTexScale > 0.001) {
                float dFloor = clamp(abs(vWorldPos.y - uZoneBoundsMin.y) * 1.25, 0.0, 1.0);
                float dCeil = clamp(abs(uZoneBoundsMax.y - vWorldPos.y) * 1.05, 0.0, 1.0);
                float dWallX = clamp(min(abs(vWorldPos.x - uZoneBoundsMin.x), abs(uZoneBoundsMax.x - vWorldPos.x)) * 0.95, 0.0, 1.0);
                float dWallZ = clamp(min(abs(vWorldPos.z - uZoneBoundsMin.z), abs(uZoneBoundsMax.z - vWorldPos.z)) * 0.95, 0.0, 1.0);
                float edgeContact = min(min(dFloor, dCeil), min(dWallX, dWallZ));
                float cornerPocket = 1.0 - (1.0 - dFloor) * (1.0 - min(dWallX, dWallZ)) * 0.52;
                ao = mix(0.50, 1.0, smoothstep(0.0, 0.95, edgeContact)) * cornerPocket;
            }

            float NdotV = max(dot(N, V), 0.001);
            vec3 F0 = mix(vec3(0.048), albedo, uMetallic);

            // Roughness-Mipmapped Tropical Luxury IBL: sharp reflections on marble/metal, soft ocean/gallery glow on stone!
            vec3 R = reflect(-V, N);
            float iblLod = clamp(rough * rough * 5.6, 0.0, 5.5);
            vec3 envSpec = pow(textureLod(uEnvMap, R, iblLod).rgb, vec3(2.2));
            vec3 skyFill = vec3(0.32, 0.42, 0.46);
            vec3 oceanBounce = vec3(0.08, 0.34, 0.42);
            vec3 hemiIrrad = mix(oceanBounce, skyFill, N.y * 0.5 + 0.5);
            // Radiant turquoise indirect ocean fill grazing in through panoramic ±X glass viewing walls
            hemiIrrad += vec3(0.04, 0.24, 0.32) * abs(N.x);

            vec3 F_ibl = fresnelSchlick(NdotV, F0);
            vec3 kD_ibl = (1.0 - F_ibl) * (1.0 - uMetallic);
            float specReflStrength = mix(1.18, 0.24, rough);
            vec3 ambient = (kD_ibl * albedo * hemiIrrad + envSpec * F_ibl * specReflStrength) * ao;

            // Key Dramatic Tropical Sun / Architectural Gallery Directional Key + Rotated Poisson Soft PCF Shadow!
            vec3 Lo = vec3(0.0);
            vec3 sunDir = normalize(vec3(0.38, 0.87, 0.31));
            {
                vec3 L = sunDir;
                vec3 H = normalize(V + L);
                float NdotL = max(dot(N, L), 0.0);
                if (NdotL > 0.0) {
                    float shadowVis = computeShadowFactor(vLightSpacePos, NdotL);
                    float D = distributionGGX(max(dot(N, H), 0.0), rough);
                    float G = geometrySmith(NdotV, NdotL, rough);
                    vec3 F = fresnelSchlick(max(dot(H, V), 0.0), F0);
                    vec3 spec = (D * G * F) / max(4.0 * NdotV * NdotL, 0.001);
                    vec3 kD = (1.0 - F) * (1.0 - uMetallic);
                    // Radiant warm sunlit tropical daylight key with crisp architectural contrast
                    vec3 keyColor = vec3(1.66, 1.56, 1.36);
                    Lo += (kD * albedo / PI + spec) * keyColor * NdotL * mix(0.16, 1.0, shadowVis);
                }

                // Backlit Organic Subsurface Scattering (SSS) on coral fans, kelp fronds, sea ferns, mantas & sea turtles!
                if (uSssParams.a > 0.01) {
                    vec3 backLightDir = normalize(L + N * 0.45);
                    float backScatter = pow(clamp(dot(V, -backLightDir), 0.0, 1.0), 2.5);
                    float wrapLight = clamp((dot(N, L) + 0.55) / 1.55, 0.0, 1.0);
                    float rimTrans = pow(1.0 - NdotV, 2.2) * 0.55;
                    vec3 sssTint = pow(clamp(uSssParams.rgb, 0.0, 1.0), vec3(1.8));
                    Lo += sssTint * (backScatter * 1.15 + wrapLight * 0.32 + rimTrans * 0.42) * uSssParams.a * vec3(1.15, 1.25, 1.12);
                }
            }

            // Up to 8 Practical Warm Chandeliers, Cove Spotlights, Vault Glow & Muzzle Flash
            for (int i = 0; i < 8; i++) {
                if (i >= uLightCount) break;
                vec3 toL = uLightPos[i] - vWorldPos;
                float dist = length(toL);
                if (dist > 34.0) continue;
                vec3 L = toL / max(dist, 0.001);
                float NdotL = max(dot(N, L), 0.0);
                if (NdotL <= 0.0) continue;

                float atten = 1.0 / (1.0 + 0.065 * dist + 0.020 * dist * dist);
                vec3 H = normalize(V + L);
                float D = distributionGGX(max(dot(N, H), 0.0), rough);
                float G = geometrySmith(NdotV, NdotL, rough);
                vec3 F = fresnelSchlick(max(dot(H, V), 0.0), F0);
                vec3 spec = (D * G * F) / max(4.0 * NdotV * NdotL, 0.001);
                vec3 kD = (1.0 - F) * (1.0 - uMetallic);
                Lo += (kD * albedo / PI + spec) * uLightCol[i] * (atten * 3.1) * NdotL;
            }

            vec3 lit = ambient + Lo + pow(clamp(uBaseColor.rgb, 0.0, 1.0), vec3(2.2)) * uEmissive * 1.6;

            // REAL-TIME PLANAR MIRROR FLOOR REFLECTION on honed Calacatta Gold marble!
            if (uIsReflectiveFloor > 0.5 && uHasPlanarRefl > 0.5 && Ngeom.y > 0.7) {
                vec2 screenUv = (vClipPos.xy / max(vClipPos.w, 0.0001)) * 0.5 + 0.5;
                vec2 perturb = N.xz * (0.012 + rough * 0.015);
                vec2 reflUv = clamp(vec2(screenUv.x, 1.0 - screenUv.y) + perturb, 0.004, 0.996);
                vec3 reflSrgb = texture(uPlanarReflTex, reflUv).rgb;
                vec3 reflLin = pow(reflSrgb, vec3(2.2));
                float glossMask = smoothstep(0.48, 0.08, rough);
                float floorFresnel = mix(0.18, 0.65, pow(1.0 - NdotV, 2.5));
                lit = mix(lit, reflLin * 1.18, floorFresnel * glossMask);
            }

            // Radiant dual-layer chromatic Worley Voronoi sunlit caustics on submerged surfaces,
            // exterior tropical reef, AND subtle indirect ocean caustic bounce onto interior luxury walls!
            bool isExteriorReef = (vWorldPos.y < -0.35) || (vWorldPos.y > 9.15) ||
                (vWorldPos.x < uZoneBoundsMin.x - 0.65) || (vWorldPos.x > uZoneBoundsMax.x + 0.65) ||
                (vWorldPos.z < -190.6) || (vWorldPos.z > 4.6);

            if (vWorldPos.y < uWaterLevel || isExteriorReef) {
                float depth = isExteriorReef
                    ? clamp(14.5 - vWorldPos.y, 1.0, 18.0) * 0.12
                    : clamp(uWaterLevel - vWorldPos.y, 0.0, 4.5);
                vec2 cUv1 = vWorldPos.xz * 0.24 + vec2(uTime * 0.070, -uTime * 0.052);
                vec2 cUv2 = (vWorldPos.xz + vWorldPos.y * 0.35) * 0.31 + vec2(-uTime * 0.056, uTime * 0.076);
                float cR = texture(uCausticTex, cUv1 + vec2(0.008, 0.0)).r * 0.65 + texture(uCausticTex, cUv2).g * 0.55;
                float cG = texture(uCausticTex, cUv1).r * 0.65 + texture(uCausticTex, cUv2 + vec2(0.0, 0.006)).g * 0.55;
                float cB = texture(uCausticTex, cUv1 - vec2(0.008, 0.005)).r * 0.65 + texture(uCausticTex, cUv2 - vec2(0.006, 0.0)).g * 0.55;
                vec3 causticRgb = pow(vec3(cR, cG, cB), vec3(1.70)) * vec3(0.62, 1.38, 1.46);
                float upBias = clamp(Ngeom.y * 0.65 + 0.48, 0.24, 1.0);
                lit += causticRgb * upBias * (isExteriorReef ? 0.92 : (1.05 * exp(-depth * 0.20)));
                if (!isExteriorReef) {
                    vec3 absorb = exp(-vec3(0.36, 0.09, 0.06) * depth);
                    lit = lit * mix(vec3(1.0), absorb, 0.68) + vec3(0.015, 0.18, 0.24) * (1.0 - exp(-depth * 0.22));
                } else {
                    // Seamless tropical ocean aerial perspective blending distant seabed & arches into sunlit turquoise dome
                    float extDist = length(uCamPos - vWorldPos);
                    vec3 viewRay = (vWorldPos - uCamPos) / max(extDist, 0.001);
                    vec3 oceanHorizon = mix(
                        vec3(0.018, 0.245, 0.365),
                        vec3(0.055, 0.520, 0.625),
                        smoothstep(-0.32, 0.20, viewRay.y)
                    );
                    float oceanScatter = 1.0 - exp(-max(extDist - 8.5, 0.0) * 0.028);
                    lit = mix(lit, oceanHorizon, clamp(oceanScatter, 0.0, 0.95));
                }
            } else if (uWorldTexScale > 0.001) {
                // Radiant indirect ocean caustic shimmer bouncing inside dry tunnels & mansions near outer glass walls!
                float distToOuterX = min(abs(vWorldPos.x - uZoneBoundsMin.x), abs(uZoneBoundsMax.x - vWorldPos.x));
                float windowProx = 1.0 - smoothstep(0.4, 7.2, distToOuterX);
                if (windowProx > 0.02) {
                    vec2 bUv1 = vec2(vWorldPos.z + vWorldPos.x * 0.4, vWorldPos.y * 0.8) * 0.21 + vec2(uTime * 0.055, -uTime * 0.040);
                    vec2 bUv2 = vec2(vWorldPos.z - vWorldPos.x * 0.3, vWorldPos.y * 0.6) * 0.28 + vec2(-uTime * 0.042, uTime * 0.058);
                    float bC = texture(uCausticTex, bUv1).r * 0.58 + texture(uCausticTex, bUv2).g * 0.52;
                    float bouncePeak = pow(clamp(bC, 0.0, 1.0), 2.0);
                    float ceilingOrWall = clamp(0.45 + abs(Ngeom.x) * 0.45 + max(-Ngeom.y, 0.0) * 0.65, 0.25, 1.0);
                    lit += albedo * vec3(0.24, 0.92, 1.02) * bouncePeak * windowProx * ceilingOrWall * 0.48;
                }
            }

            // Subtle interior depth haze (skipped for exterior reef which already uses seamless ocean scattering)
            if (!isExteriorReef) {
                float camDist = length(uCamPos - vWorldPos);
                float fog = clamp((camDist - 26.0) / 84.0, 0.0, 0.42);
                vec3 fogCol = (uCamPos.y < uWaterLevel) ? vec3(0.018, 0.19, 0.26) : vec3(0.14, 0.26, 0.32);
                lit = mix(lit, fogCol, fog);
            }

            if (uOutputSrgb > 0.5) {
                vec3 m = lit / (lit + vec3(1.0));
                fragColor = vec4(pow(m, vec3(1.0 / 2.2)), uBaseColor.a);
            } else {
                fragColor = vec4(lit, uBaseColor.a);
            }
        }
    """

    // =========================================================================
    // 3. TRUE OPTICAL REFRACTIVE ARCHITECTURAL GLASS + VORONOI PRISMATIC FRACTURES
    // =========================================================================
    const val GLASS_VERTEX = """#version 300 es
        precision highp float;
        precision highp int;

        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;

        uniform mat4 uMvp;
        uniform mat4 uModel;
        uniform mat3 uNormalMat;
        uniform float uDamage;
        uniform float uStabilized;
        uniform float uIsOuterWall;
        uniform float uTime;

        out vec3 vWorldPos;
        out vec3 vNormal;
        out vec2 vUv;
        out vec4 vClipPos;

        void main() {
            vec3 p = aPos;
            // Hydrostatic ocean-pressure micro-shudder on critically fractured outer panes right before blowout!
            if (uIsOuterWall > 0.5 && uDamage > 0.45 && uStabilized < 0.5) {
                float stress = (uDamage - 0.45) * 1.8;
                float centerMask = clamp(1.0 - length(aUv - vec2(0.5)) * 1.9, 0.0, 1.0);
                float shudder = sin(uTime * 46.0 + aPos.x * 19.0 + aPos.y * 23.0) * 0.016 * stress * centerMask;
                p += aNormal * shudder;
            }
            vec4 world = uModel * vec4(p, 1.0);
            vWorldPos = world.xyz;
            vNormal = normalize(uNormalMat * aNormal);
            vUv = aUv;
            vec4 clip = uMvp * vec4(p, 1.0);
            vClipPos = clip;
            gl_Position = clip;
        }
    """

    const val GLASS_FRAGMENT = """#version 300 es
        precision highp float;
        precision highp int;

        in vec3 vWorldPos;
        in vec3 vNormal;
        in vec2 vUv;
        in vec4 vClipPos;

        uniform vec3 uCamPos;
        uniform vec3 uGlassTint;
        uniform float uBaseAlpha;
        uniform float uDamage;
        uniform float uStabilized;
        uniform float uIsOuterWall;
        uniform float uIsHexCell;
        uniform float uWaterLevel;
        uniform float uTime;
        uniform float uFlash;
        uniform int uCrackCount;
        uniform vec4 uCracks[4];
        uniform float uHasSceneTex;
        uniform float uOutputSrgb;
        uniform float uUltraQuality;

        uniform sampler2D uSceneTex;
        uniform samplerCube uEnvMap;
        uniform sampler2D uCausticTex;

        out vec4 fragColor;

        vec2 hash22(vec2 p) {
            p = vec2(dot(p, vec2(127.1, 311.7)), dot(p, vec2(269.5, 183.3)));
            return fract(sin(p) * 43758.5453);
        }

        // Fast 2D cellular Voronoi edge distance for realistic tempered-glass craze & jagged fracture networks
        float voronoiCrackEdge(vec2 x) {
            vec2 n = floor(x);
            vec2 f = fract(x);
            float md1 = 8.0;
            float md2 = 8.0;
            for (int j = -1; j <= 1; j++) {
                for (int i = -1; i <= 1; i++) {
                    vec2 g = vec2(float(i), float(j));
                    vec2 o = hash22(n + g);
                    vec2 r = g + o - f;
                    float d = dot(r, r);
                    if (d < md1) {
                        md2 = md1;
                        md1 = d;
                    } else if (d < md2) {
                        md2 = d;
                    }
                }
            }
            return sqrt(md2) - sqrt(md1);
        }

        void main() {
            vec3 N = normalize(vNormal);
            vec3 V = normalize(uCamPos - vWorldPos);
            if (dot(N, V) < 0.0) N = -N;

            // Exact edge distance: 6-sided flat-top geodesic hexagon SDF OR rectangular architectural pane
            float edge;
            if (uIsHexCell > 0.5) {
                vec2 hp = vec2((vUv.x - 0.5) * 2.0, (vUv.y - 0.5) * 1.7320508);
                vec2 q = abs(hp);
                float hexDist = max(q.y, q.x * 0.8660254 + q.y * 0.5);
                edge = clamp(1.0 - hexDist / 0.8660254, 0.0, 1.0) * 0.5;
            } else {
                edge = min(min(vUv.x, 1.0 - vUv.x), min(vUv.y, 1.0 - vUv.y));
            }
            float frameOuterW = (uIsHexCell > 0.5) ? 0.024 : 0.026;
            float outerFrame = 1.0 - smoothstep(frameOuterW * 0.45, frameOuterW, edge);
            float innerBronzeLine = smoothstep(frameOuterW * 0.85, frameOuterW * 1.15, edge) *
                (1.0 - smoothstep(frameOuterW * 1.15, frameOuterW * 1.65, edge));
            float innerBevel = smoothstep(frameOuterW * 1.45, frameOuterW * 2.25, edge) *
                (1.0 - smoothstep(frameOuterW * 2.25, frameOuterW * 3.40, edge));

            // Organic Jagged Voronoi Spiderweb Fractures + Crushed Frost Crater + Prismatic Dispersion
            float crackMask = 0.0;
            float frostCrater = 0.0;
            float prismEdge = 0.0;
            float rivuletMask = 0.0;
            vec2 crackDistort = vec2(0.0);

            if (uCrackCount > 0) {
                for (int i = 0; i < 4; i++) {
                    if (i >= uCrackCount) break;
                    vec2 center = uCracks[i].xy;
                    float strength = uCracks[i].z;
                    vec2 d = vUv - center;
                    float r = length(d);
                    float ang = atan(d.y, d.x);

                    // Jagged angular-warped Voronoi spiderweb (branching & forked stress lines, never smooth sine rings!)
                    float warp = (hash22(vec2(floor(ang * 5.0 + float(i) * 3.1), float(i))).x - 0.5) * 0.22;
                    vec2 polarWarp = vec2(ang * 2.85 + sin(r * 14.0 + float(i) * 2.7) * 0.28 + warp, log(r + 0.055) * 3.4);
                    float vEdge = voronoiCrackEdge(polarWarp * 1.35 + vec2(float(i) * 4.3, 0.0));
                    float radialExtent = smoothstep(0.66 * strength + 0.14, 0.015, r);
                    float spiderLine = (1.0 - smoothstep(0.012, 0.058, vEdge)) * radialExtent;

                    // Secondary fine jagged cellular stress rings around impact crater
                    float fineEdge = voronoiCrackEdge(d * 13.5 + vec2(float(i) * 7.1, 2.3));
                    float fineCraze = (1.0 - smoothstep(0.014, 0.068, fineEdge)) * smoothstep(0.36 * strength, 0.01, r);

                    // Crushed milky-white bullet frost core right at point of impact
                    float coreFrost = smoothstep(0.062 * strength, 0.008, r);
                    frostCrater = max(frostCrater, coreFrost);

                    float localCrack = max(max(spiderLine, fineCraze * 0.88), coreFrost);
                    crackMask = max(crackMask, localCrack);
                    prismEdge = max(prismEdge, (1.0 - smoothstep(0.025, 0.095, vEdge)) * radialExtent);
                    if (r > 0.001) {
                        crackDistort += (d / r) * (spiderLine * 0.055 + fineCraze * 0.032);
                    }

                    // Pressurized pinhole leak rivulets trickling downward from bullet crater on cracked outer ocean glass!
                    if (uIsOuterWall > 0.5 && uStabilized < 0.5 && vUv.y < center.y + 0.02) {
                        float dropDist = center.y - vUv.y;
                        float wiggle = sin(vUv.y * 28.0 - uTime * 10.5 + float(i) * 2.7) * 0.018;
                        float dxStream = abs((vUv.x - center.x) + wiggle);
                        float streamW = 0.018 + dropDist * 0.036;
                        float beadPulse = 0.55 + 0.45 * sin(vUv.y * 44.0 + uTime * 15.0 + float(i) * 1.9);
                        float rStream = (1.0 - smoothstep(streamW * 0.35, streamW, dxStream)) *
                            smoothstep(-0.02, 0.04, dropDist) * beadPulse;
                        rivuletMask = max(rivuletMask, rStream);
                        crackDistort += vec2(sin(vUv.y * 30.0 + uTime * 12.0) * rStream * 0.025, rStream * 0.018);
                    }
                }
            }

            // Progressive tempered-glass cellular "dicing" craze across the entire pane at high damage!
            if (uDamage > 0.38) {
                float diceEdge = voronoiCrackEdge(vUv * 16.0 + vec2(3.7, 1.9));
                float diceLine = (1.0 - smoothstep(0.016, 0.072, diceEdge)) * smoothstep(0.38, 0.88, uDamage) * 0.95;
                crackMask = max(crackMask, diceLine);
                prismEdge = max(prismEdge, diceLine * 0.75);
                crackDistort += vec2(diceLine * 0.024, -diceLine * 0.020);
            }

            vec3 Nglass = normalize(N + vec3(crackDistort.x * 9.5, crackDistort.y * 9.5, 0.0));
            float ndotv = clamp(dot(Nglass, V), 0.0, 1.0);
            float fresnel = 0.05 + 0.95 * pow(1.0 - ndotv, 3.6);

            // Crisp architectural chandelier & sunlit underwater ocean reflection
            vec3 envRefl = pow(texture(uEnvMap, reflect(-V, Nglass)).rgb, vec3(2.2));
            vec3 L = normalize(vec3(0.42, 0.84, 0.34));
            vec3 H = normalize(V + L);
            float sunGlint = pow(max(dot(Nglass, H), 0.0), 140.0) * 2.2;

            // Crisp dual-layer sunlit Voronoi ocean caustics shimmering across outer ocean glass panes
            float caustic = 0.0;
            if (uIsOuterWall > 0.5) {
                vec2 gUv1 = vec2(vWorldPos.z + vWorldPos.x, vWorldPos.y) * 0.22 + vec2(uTime * 0.055, -uTime * 0.042);
                vec2 gUv2 = vec2(vWorldPos.z - vWorldPos.x, vWorldPos.y) * 0.29 + vec2(-uTime * 0.045, uTime * 0.062);
                float cA = texture(uCausticTex, gUv1).r;
                float cB = texture(uCausticTex, gUv2).g;
                caustic = pow(cA * 0.65 + cB * 0.55, 1.8) * 0.34;
            }

            // Physical Optical Glass Refraction sampling uSceneTex + Chromatic Prism Dispersion along fractures & bevels!
            vec3 tintLin = pow(uGlassTint, vec3(2.2));
            vec3 refractedScene = tintLin * 0.55;
            float hasRefract = 0.0;
            if (uHasSceneTex > 0.5) {
                hasRefract = 1.0;
                vec2 screenUv = (vClipPos.xy / max(vClipPos.w, 0.0001)) * 0.5 + 0.5;
                // Subtle real IOR bend on intact beveled panes, dramatic lensing across jagged cracks & rivulets
                vec2 bevelDir = normalize(vUv - vec2(0.5) + vec2(0.0001));
                vec2 baseRefract = bevelDir * innerBevel * 0.012 + (Nglass.xy - N.xy) * 0.014;
                vec2 refractOff = baseRefract + crackDistort * 0.22 + vec2(0.0, rivuletMask * 0.016);
                vec2 rUv = clamp(screenUv + refractOff, 0.004, 0.996);

                if (uUltraQuality > 0.5 && (prismEdge > 0.05 || innerBevel > 0.08 || fresnel > 0.42)) {
                    // Physical RGB chromatic prism dispersion along cleaved fracture faces & thick glass bevels!
                    float dispAmt = 0.0022 + prismEdge * 0.0068 + innerBevel * 0.0030;
                    vec2 dispDir = normalize(refractOff + bevelDir * 0.001) * dispAmt;
                    refractedScene = vec3(
                        texture(uSceneTex, clamp(rUv + dispDir, 0.003, 0.997)).r,
                        texture(uSceneTex, rUv).g,
                        texture(uSceneTex, clamp(rUv - dispDir, 0.003, 0.997)).b
                    );
                } else {
                    refractedScene = texture(uSceneTex, rUv).rgb;
                }
                // Tempered-glass green-aqua crystal edge absorption (thick panes glow subtle emerald along bevels)
                vec3 crystalAbsorb = mix(vec3(0.95, 0.99, 1.0), vec3(0.76, 0.98, 0.96), innerBevel * 0.72 + (uIsOuterWall * 0.24));
                refractedScene *= mix(vec3(1.0), crystalAbsorb * mix(vec3(1.0), tintLin + vec3(0.45), 0.22), 0.85);
            }

            vec3 col = mix(refractedScene, envRefl * 1.42, clamp(fresnel * 0.52 + 0.06, 0.06, 0.66));
            col += vec3(0.32, 0.98, 1.02) * (caustic * 1.15 + innerBevel * 0.42);

            // Prismatic chromatic dispersion glint along cleaved glass fracture faces!
            vec3 prismCol = vec3(
                0.55 + 0.45 * sin(vUv.x * 26.0 + ndotv * 10.0),
                0.70 + 0.30 * sin(vUv.y * 26.0 + ndotv * 10.0 + 2.1),
                0.85 + 0.15 * sin((vUv.x + vUv.y) * 22.0 + ndotv * 10.0 + 4.2)
            );
            col += vec3(1.20, 1.34, 1.44) * (sunGlint * 0.72 + crackMask * 1.65);
            col += prismCol * prismEdge * (0.58 + fresnel * 0.75);
            col = mix(col, vec3(0.94, 0.98, 1.0), frostCrater * 0.68);

            // Shimmering turquoise pinhole water rivulets streaking down cracked outer glass
            if (rivuletMask > 0.02) {
                col = mix(col, refractedScene * vec3(0.75, 1.12, 1.18) + envRefl * 0.85 + vec3(0.24, 0.82, 0.92), rivuletMask * 0.74);
            }

            // Sleek matte-titanium structural honeycomb mullion + hairline champagne-bronze inlay
            vec3 titaniumFrame = vec3(0.032, 0.044, 0.058) + envRefl * 0.22;
            vec3 bronzeTrim = vec3(0.70, 0.52, 0.26) * (0.58 + envRefl * 1.05);
            col = mix(col, bronzeTrim, innerBronzeLine);
            col = mix(col, titaniumFrame, outerFrame);

            // Stabilizer crystalline emerald sealant sheen
            if (uStabilized > 0.5) {
                float gridX = 1.0 - smoothstep(0.0, 0.08, abs(fract(vUv.x * 6.0) - 0.5));
                float gridY = 1.0 - smoothstep(0.0, 0.08, abs(fract(vUv.y * 6.0) - 0.5));
                float sealGrid = max(gridX, gridY) * 0.25;
                col = mix(col, vec3(0.05, 0.68, 0.48), 0.38 + sealGrid);
            }

            // Meniscus wet waterline sparkle & submerged turquoise tint
            float waterDist = vWorldPos.y - uWaterLevel;
            if (uWaterLevel > -0.15 && abs(waterDist) < 0.055) {
                float meniscus = 1.0 - smoothstep(0.0, 0.055, abs(waterDist));
                col += vec3(0.78, 0.98, 1.0) * meniscus * 0.62;
            }
            if (waterDist < 0.0) {
                col = mix(col, vec3(0.02, 0.26, 0.34), 0.28);
            }

            // Bullet impact flash
            col += vec3(0.95, 1.15, 1.25) * uFlash;

            if (uOutputSrgb > 0.5) {
                vec3 m = col / (col + vec3(1.0));
                col = pow(m, vec3(1.0 / 2.2));
            }

            // Blend optical refraction seamlessly where physical bending occurs (bevels, cracks, prism splinters, rivulets, outer panes)
            // while keeping intact interior glass panes crystal-clear so floodwater & layered rooms remain 100% crisp behind them!
            float frameAlpha = max(outerFrame * 0.96, innerBronzeLine * 0.90);
            float crackAlpha = max(max(crackMask * 0.95, frostCrater * 0.92), rivuletMask * 0.80);
            float stabAlpha = (uStabilized > 0.5) ? 0.68 : 0.0;
            float baseGlassAlpha = clamp(uBaseAlpha + fresnel * 0.44 + innerBevel * 0.24 + sunGlint * 0.35 + caustic * 0.30, 0.12, 0.76);
            float refractBlend = clamp(innerBevel * 1.15 + crackMask * 1.15 + prismEdge * 0.95 + rivuletMask * 0.90 + uIsOuterWall * 0.42, 0.0, 1.0);
            float opticalAlpha = (hasRefract > 0.5)
                ? mix(baseGlassAlpha, clamp(0.76 + fresnel * 0.18 + crackMask * 0.20, 0.72, 0.96), refractBlend)
                : baseGlassAlpha;
            float finalAlpha = clamp(max(max(opticalAlpha, frameAlpha), max(crackAlpha, stabAlpha)) + uFlash * 0.3, 0.12, 0.97);

            fragColor = vec4(col, finalAlpha);
        }
    """

    // =========================================================================
    // 4. REAL-FLOW SHALLOW-WATER GERSTNER SURFACE + PLANAR MIRROR + RGB REFRACTION
    // =========================================================================
    const val WATER_VERTEX = """#version 300 es
        precision highp float;
        precision highp int;

        layout(location = 0) in vec3 aPos;
        layout(location = 2) in vec2 aUv;

        uniform mat4 uMvp;
        uniform mat4 uModel;
        uniform float uTime;
        uniform float uTurbulence;
        uniform float uFloorY;
        uniform float uMaxFluidDepth;
        uniform vec3 uBreachOrigin;
        uniform int uRippleCount;
        uniform vec4 uRipples[12]; // xy = worldXZ, z = ageSec, w = strength

        uniform sampler2D uFluidMap;   // R = renderEta/maxDepth, G = velX, B = velZ, A = localDepth/maxDepth
        uniform sampler2D uFoamBedMap; // R = advected foam, G = obstacleProx, B = bedHeight/maxDepth, A = drainCutout

        out vec3 vWorldPos;
        out vec4 vClipPos;
        out vec2 vFlowVel;
        out float vDepth;
        out float vFoam;
        out float vCrest;
        out float vObstacleProx;
        out float vCutout;

        void main() {
            vec4 world = uModel * vec4(aPos, 1.0);
            vec4 fluid = textureLod(uFluidMap, aUv, 0.0);
            vec4 aux = textureLod(uFoamBedMap, aUv, 0.0);
            float renderEta = fluid.r * uMaxFluidDepth;
            float localDepth = fluid.a * uMaxFluidDepth;
            vec2 flowVel = (fluid.gb - 0.5) * 8.4;
            float obstacleProx = aux.g;
            float cutoutMask = aux.a;

            // Directional non-axis-aligned Gerstner-style rolling waves scaled by depth & turbulence
            float depthWeight = smoothstep(0.01, 0.22, localDepth);
            float obsDamp = 1.0 - obstacleProx * 0.42;
            float ampScale = (0.38 + uTurbulence * 0.62) * depthWeight * obsDamp;

            vec2 d1 = normalize(vec2(0.84, 0.54));
            vec2 d2 = normalize(vec2(-0.46, 0.89));
            vec2 d3 = normalize(vec2(0.92, -0.39));
            vec2 d4 = normalize(vec2(-0.78, -0.62));

            float p1 = dot(world.xz, d1) * 1.45 + uTime * 2.45;
            float p2 = dot(world.xz, d2) * 2.15 - uTime * 2.95;
            float p3 = dot(world.xz, d3) * 3.35 + uTime * 3.80;
            float p4 = dot(world.xz, d4) * 4.90 - uTime * 4.55;

            float gH = (sin(p1) * 0.036 + sin(p2) * 0.025 + sin(p3) * 0.015 + sin(p4) * 0.009) * ampScale;
            // Subtle horizontal Gerstner orbital steepening
            world.xz += (d1 * cos(p1) * 0.024 + d2 * cos(p2) * 0.016) * ampScale;

            // Interactive expanding concentric capillary waves (footsteps, wakes, bullets, shards, waterfalls)
            float rippleH = 0.0;
            for (int i = 0; i < 12; i++) {
                if (i >= uRippleCount) break;
                vec4 rip = uRipples[i];
                float age = rip.z;
                float dist = length(world.xz - rip.xy);
                float radius = age * 3.8 + 0.15;
                float ringEnv = exp(-abs(dist - radius) * 3.6) * exp(-age * 1.15);
                rippleH += sin((dist - radius) * 14.0) * ringEnv * 0.048 * rip.w * depthWeight * obsDamp;
            }

            // Use renderEta (flat against walls & furniture) so water never ramps upward onto obstacles!
            float finalY = uFloorY + renderEta + gH + rippleH;
            world.y = finalY;

            vWorldPos = world.xyz;
            vFlowVel = flowVel;
            vDepth = localDepth;
            vObstacleProx = obstacleProx;
            vCutout = cutoutMask;
            vCrest = clamp((gH + rippleH) * 14.0 + 0.35, 0.0, 1.0);
            float dBreach = length(world.xz - uBreachOrigin.xz);
            float breachFoam = exp(-dBreach * 0.42) * uTurbulence * 0.72 * depthWeight;
            vFoam = clamp(aux.r * 1.22 + breachFoam + max(0.0, vCrest - 0.72) * 0.75 * uTurbulence, 0.0, 1.0);

            vec4 localDisplaced = vec4(aPos.x, finalY - uModel[3][1], aPos.z, 1.0);
            vec4 clip = uMvp * localDisplaced;
            vClipPos = clip;
            gl_Position = clip;
        }
    """

    const val WATER_FRAGMENT = """#version 300 es
        precision highp float;
        precision highp int;

        in vec3 vWorldPos;
        in vec4 vClipPos;
        in vec2 vFlowVel;
        in float vDepth;
        in float vFoam;
        in float vCrest;
        in float vObstacleProx;
        in float vCutout;

        uniform vec3 uCamPos;
        uniform float uTime;
        uniform float uHasSceneTex;
        uniform float uHasPlanarRefl;
        uniform float uOutputSrgb;
        uniform int uRippleCount;
        uniform vec4 uRipples[12];

        uniform sampler2D uSceneTex;
        uniform samplerCube uEnvMap;
        uniform sampler2D uWaterNormalMap;
        uniform sampler2D uCausticTex;
        uniform sampler2D uPlanarReflTex;

        out vec4 fragColor;

        void main() {
            // Cleanly clip dry cells and 2F stairwell/atrium/shattered floor cutouts so water flows around & drops cleanly!
            if (vDepth < 0.010 || vCutout > 0.42) discard;

            // Dual-phase flow-map advection along live shallow-water velocity (vFlowVel)
            float flowSpd = length(vFlowVel);
            vec2 fDir = flowSpd > 0.08 ? (vFlowVel / flowSpd) : vec2(1.0, 0.0);
            vec2 fPerp = vec2(-fDir.y, fDir.x);

            vec2 baseUv = vWorldPos.xz * 0.24;
            vec2 flowDir = vFlowVel * 0.095 + vec2(0.035, -0.025);
            float cycle = 1.65;
            float phase0 = fract(uTime / cycle);
            float phase1 = fract(uTime / cycle + 0.5);
            float flowBlend = abs(2.0 * phase0 - 1.0);

            vec3 nA = texture(uWaterNormalMap, baseUv - flowDir * phase0 * cycle).xyz * 2.0 - 1.0;
            vec3 nB = texture(uWaterNormalMap, baseUv * 1.13 + vec2(0.37, 0.61) - flowDir * phase1 * cycle).xyz * 2.0 - 1.0;
            vec3 flowNorm = mix(nA, nB, flowBlend);

            // Anisotropic velocity-aligned current filaments that visibly curve & split around couches, tables & pillars
            vec2 alongFlow = vec2(dot(vWorldPos.xz, fDir), dot(vWorldPos.xz, fPerp));
            vec2 streakUv1 = vec2(alongFlow.x * 0.19 - uTime * (0.26 + flowSpd * 0.22), alongFlow.y * 0.86);
            vec2 streakUv2 = vec2(alongFlow.x * 0.31 - uTime * (0.34 + flowSpd * 0.28) + 0.41, alongFlow.y * 1.34);
            float s1 = texture(uCausticTex, streakUv1).b;
            float s2 = texture(uCausticTex, streakUv2).r;
            float currentVis = smoothstep(0.22, 1.55, flowSpd) * smoothstep(0.014, 0.15, vDepth);
            float currentRibbons = pow(clamp(s1 * 0.62 + s2 * 0.48, 0.0, 1.0), 2.0) * currentVis;
            vec2 currentSlope = fPerp * ((s1 - 0.5) * 0.42 * currentVis);

            // Fine cross-angled capillary micro-ripples for crisp diamond sunlight sparkles
            vec2 microUv = vec2(vWorldPos.x * 0.62 - vWorldPos.z * 0.34, vWorldPos.x * 0.34 + vWorldPos.z * 0.62);
            vec3 nMicro = texture(uWaterNormalMap, microUv + vec2(uTime * 0.08, -uTime * 0.06)).xyz * 2.0 - 1.0;

            // Analytic radial normal perturbation from live interactive ripple rings!
            vec2 ripGrad = vec2(0.0);
            float ripFoam = 0.0;
            for (int i = 0; i < 12; i++) {
                if (i >= uRippleCount) break;
                vec4 rip = uRipples[i];
                vec2 delta = vWorldPos.xz - rip.xy;
                float dist = length(delta);
                if (dist > 0.04 && dist < 8.0) {
                    float radius = rip.z * 3.8 + 0.15;
                    float env = exp(-abs(dist - radius) * 3.4) * exp(-rip.z * 1.05) * rip.w;
                    float slope = cos((dist - radius) * 14.0) * env * 0.55;
                    ripGrad += (delta / dist) * slope;
                    ripFoam += env * smoothstep(0.0, 0.35, rip.w) * 0.32;
                }
            }

            vec3 N = normalize(vec3(
                flowNorm.x * 0.52 + nMicro.x * 0.28 + currentSlope.x - ripGrad.x * 1.15,
                1.0,
                flowNorm.y * 0.52 + nMicro.y * 0.28 + currentSlope.y - ripGrad.y * 1.15
            ));
            vec3 V = normalize(uCamPos - vWorldPos);
            bool lookingFromUnder = (dot(N, V) < 0.0);
            if (lookingFromUnder) N = -N;

            float ndotv = clamp(dot(N, V), 0.0, 1.0);
            // Crisp air-water Fresnel tuned so rolling water stays unmistakably legible on transparent glass floors
            float fresnel = 0.09 + 0.91 * pow(1.0 - ndotv, 3.4);

            // Chromatic-aberration RGB refraction of the submerged glass floor, marble, caustics & furniture
            vec2 screenUv = (vClipPos.xy / max(vClipPos.w, 0.0001)) * 0.5 + 0.5;
            float refractStrength = clamp(0.024 + vDepth * 0.022, 0.020, 0.064);
            vec2 uvR = clamp(screenUv + N.xz * (refractStrength * 0.88), 0.004, 0.996);
            vec2 uvG = clamp(screenUv + N.xz * (refractStrength * 1.00), 0.004, 0.996);
            vec2 uvB = clamp(screenUv + N.xz * (refractStrength * 1.14), 0.004, 0.996);

            vec3 refracted;
            if (uHasSceneTex > 0.5) {
                refracted = vec3(
                    texture(uSceneTex, uvR).r,
                    texture(uSceneTex, uvG).g,
                    texture(uSceneTex, uvB).b
                );
            } else {
                refracted = vec3(0.04, 0.32, 0.40);
            }

            // Physical Beer-Lambert sunlit turquoise seawater depth absorption + shallow sheen so thin water reads clearly
            float opticalDepth = vDepth + 0.24;
            vec3 transmittance = exp(-vec3(0.72, 0.19, 0.11) * opticalDepth * 1.45);
            vec3 deepTurquoise = vec3(0.015, 0.30, 0.42);
            vec3 waterBody = refracted * transmittance + deepTurquoise * (1.0 - transmittance) * 0.92;

            // Sunlit turquoise subsurface wave-crest glow + animated shallow caustics + curving current shimmer!
            vec3 L = normalize(vec3(0.42, 0.84, 0.34));
            float sss = pow(clamp(dot(V, -L + N * 0.52), 0.0, 1.0), 2.6) * (0.25 + vCrest * 0.75) * 0.52;
            float surfCaustic = texture(uCausticTex, vWorldPos.xz * 0.32 - flowDir * uTime * 0.45).r;
            waterBody += vec3(0.06, 0.68, 0.78) * (sss + pow(surfCaustic, 2.2) * 0.22);
            waterBody += vec3(0.30, 0.84, 0.92) * (currentRibbons * 0.28);

            // Live Planar Room Reflection (mirrors real chandeliers, glass corridors, furniture & sky!)
            vec3 envRefl = pow(texture(uEnvMap, reflect(-V, N)).rgb, vec3(2.2));
            vec3 reflectionCol = envRefl * 1.25;
            if (uHasPlanarRefl > 0.5 && !lookingFromUnder) {
                vec2 reflUv = clamp(vec2(screenUv.x, 1.0 - screenUv.y) + N.xz * 0.052, 0.004, 0.996);
                vec3 planarLin = pow(texture(uPlanarReflTex, reflUv).rgb, vec3(2.2));
                reflectionCol = mix(envRefl * 1.15, planarLin * 1.18, 0.82);
            }

            // Crisp sunlit & chandelier micro-glint specular sparkles across every wave slope
            vec3 H = normalize(V + L);
            vec3 H2 = normalize(V + normalize(vec3(-0.35, 0.90, -0.25)));
            float specTight = pow(max(dot(N, H), 0.0), 190.0) * 3.4 + pow(max(dot(N, H2), 0.0), 140.0) * 1.4;
            float specBroad = pow(max(dot(N, H), 0.0), 30.0) * 0.42;

            // If viewing underside of floodwater from submerged camera: Snell's Window + TIR!
            float reflWeight = lookingFromUnder
                ? smoothstep(0.58, 0.76, 1.0 - ndotv) * 0.85
                : clamp(fresnel * 0.92, 0.10, 0.92);

            vec3 col = mix(waterBody, reflectionCol, reflWeight);
            col += vec3(1.10, 1.28, 1.34) * (specTight + specBroad);

            // Lacy Voronoi cellular whitewater foam:
            // - Breach plunge pools, advancing flood bore, & player/drone wakes (vFoam)
            // - Animated meniscus foam rings hugging every wall, pillar, couch, table & stair riser (obsRing)
            // - Velocity-aligned aerated current streaks curving around obstacles (currentRibbons)
            vec2 foamUv = vWorldPos.xz * 0.46 - flowDir * uTime * 0.38;
            vec2 foamSample = texture(uCausticTex, foamUv).ba;
            float shoreLine = (1.0 - smoothstep(0.010, 0.14, vDepth)) * 0.84;
            float flowSpeedFoam = smoothstep(0.90, 3.0, flowSpd) * 0.42;
            float lapWave = 0.74 + 0.26 * sin(uTime * 4.8 + vWorldPos.x * 3.1 + vWorldPos.z * 2.7);
            float obsRing = smoothstep(0.16, 0.84, vObstacleProx) * smoothstep(0.010, 0.22, vDepth) * lapWave * (0.78 + clamp(flowSpd * 0.28, 0.0, 0.46));
            float rawFoam = clamp(vFoam + shoreLine + flowSpeedFoam + obsRing * 0.92 + currentRibbons * 0.46 + ripFoam * 1.35, 0.0, 1.0);
            float lacyMask = smoothstep(0.22, 0.72, rawFoam * (0.58 + foamSample.x * 0.75) * (0.65 + foamSample.y * 0.55));
            vec3 foamCol = vec3(0.91, 0.98, 1.0) * (0.86 + 0.25 * max(dot(N, L), 0.0));
            col = mix(col, foamCol, clamp(lacyMask * 0.86 + obsRing * 0.22, 0.0, 0.92));

            if (uOutputSrgb > 0.5) {
                vec3 m = col / (col + vec3(1.0));
                col = pow(m, vec3(1.0 / 2.2));
            }

            // Soft feathered shoreline alpha so the advancing flood front hugs glass, stairs & furniture cleanly
            float edgeFade = smoothstep(0.008, 0.036, vDepth);
            if (uHasSceneTex > 0.5) {
                fragColor = vec4(col, edgeFade);
            } else {
                fragColor = vec4(col, edgeFade * clamp(0.62 + fresnel * 0.35 + lacyMask * 0.35, 0.55, 0.96));
            }
        }
    """

    // =========================================================================
    // 4B. TRUE REFRACTIVE 6-MODE WATER INGRESS (HEX-LOCKED 3D TORRENT PRISMS,
    //     PLUNGE COLLARS, 1F GEYSERS, DOORWAY SURGES, EXTERIOR SUCTION VORTEX
    //     & TRANSLUCENT HEAD-ON HEX APERTURE CORE)
    // =========================================================================
    const val BREACH_FLOW_VERTEX = """#version 300 es
        precision highp float;
        precision highp int;

        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;

        uniform mat4 uMvp;
        uniform mat4 uModel;
        uniform mat3 uNormalMat;
        uniform float uTime;
        uniform float uFlowSpeed;
        uniform float uFlowMode; // 0=hex-to-round stream/cascade, 1=plunge collar, 2=floor geyser, 3=doorway surge, 4=exterior suction vortex, 5=hex aperture core
        uniform vec4 uArcParams; // xy = (horizLen, dropH), zw = (apertureW, apertureH); z > 0 activates decoupled parabolic bend
        uniform vec4 uMergeVec;  // xy = wall-local direction toward adjacent broken hexes, z = mergeStrength (0..1)

        out vec3 vWorldPos;
        out vec3 vNormal;
        out vec2 vUv;
        out vec4 vClipPos;

        void main() {
            vec3 p = aPos;
            vec3 n = aNormal;

            if (uFlowMode < 0.5 && uArcParams.z > 0.01) {
                // Mode 0 (Wall Hex Stream / Multi-Hex Bridge):
                // Decoupled exact hex aperture scaling + true Torricelli parabola bending (zero oval stretch!)
                float v = clamp(aPos.z, 0.0, 1.0);
                float rimLock = smoothstep(0.03, 0.22, v);

                // Exact meters in wall-local XY matching shattered hexagon bezel 1:1
                vec2 crossM = vec2(aPos.x * uArcParams.z, aPos.y * uArcParams.w);

                // Smoothly blend/widen downstream toward adjacent shattered hexes into one unified rushing wall!
                if (uMergeVec.z > 0.02) {
                    float mergeW = smoothstep(0.10, 0.52, v) * uMergeVec.z;
                    vec2 dirN = normalize(aPos.xy + vec2(0.0001));
                    float towardAdj = max(0.0, dot(dirN, uMergeVec.xy));
                    crossM += uMergeVec.xy * (towardAdj * 0.26 + 0.08) * mergeW * uArcParams.z;
                    // Also slightly broaden lateral belly as neighboring torrents coalesce
                    crossM.x *= (1.0 + mergeW * 0.16);
                }

                // Organic downstream surface turbulence (strictly 0 at v=0 so hex rim stays razor-locked!)
                float flutter = sin(v * 16.0 - uTime * (12.0 + uFlowSpeed * 2.2) + aUv.x * 12.566) * 0.038 * rimLock;
                crossM += aNormal.xy * flutter;

                // True Torricelli parabolic centerline & perpendicular frame
                float horizLen = max(uArcParams.x, 0.35);
                float dropH = max(uArcParams.y, 0.15);
                float zC = v * horizLen;
                float yC = -(v * v) * dropH;

                vec3 T = normalize(vec3(0.0, -2.0 * v * dropH, horizLen));
                vec3 U = vec3(0.0, T.z, -T.y);

                p = vec3(crossM.x, yC + crossM.y * U.y, zC + crossM.y * U.z);
                n = normalize(vec3(aNormal.x, aNormal.y * U.y, aNormal.y * U.z));
            } else if (uFlowMode > 4.5) {
                // Mode 5: Translucent Head-On Hex Aperture Core (strictly locked to hex bezel at aUv.y=1.0)
                float innerWave = (1.0 - aUv.y) * (1.0 - aUv.y);
                float pulse = sin(aUv.y * 12.0 - uTime * (10.5 + uFlowSpeed * 1.8) + aUv.x * 12.566) * 0.032 * innerWave;
                p.z += pulse;
            } else if (uFlowMode > 3.5) {
                // Mode 4: Swirling exterior ocean vortex locked crisply to hex throat at aUv.y=1.0
                float throatLock = 1.0 - smoothstep(0.70, 0.96, aUv.y);
                float swirl = sin(aUv.x * 18.8495 - uTime * 8.5 + aUv.y * 8.0) * 0.048 * throatLock;
                p += aNormal * swirl;
            } else {
                // Mode 0 (Ceiling Cascade), Mode 1 (Plunge Collar), Mode 2 (Floor Geyser), Mode 3 (Doorway Surge)
                float rimLock = (uFlowMode < 0.5) ? smoothstep(0.03, 0.22, aUv.y) : (0.28 + aUv.y * 0.72);
                float amp = (uFlowMode > 1.5 && uFlowMode < 2.5) ? 0.055 : 0.040;
                float flutter = sin(aUv.y * 15.0 - uTime * (11.5 + uFlowSpeed * 2.2) + aUv.x * 12.566) * amp * rimLock;
                p += aNormal * flutter;
            }

            vec4 world = uModel * vec4(p, 1.0);
            vWorldPos = world.xyz;
            vNormal = normalize(uNormalMat * n);
            vUv = aUv;
            vec4 clip = uMvp * vec4(p, 1.0);
            vClipPos = clip;
            gl_Position = clip;
        }
    """

    const val BREACH_FLOW_FRAGMENT = """#version 300 es
        precision highp float;
        precision highp int;

        in vec3 vWorldPos;
        in vec3 vNormal;
        in vec2 vUv;
        in vec4 vClipPos;

        uniform vec3 uCamPos;
        uniform float uTime;
        uniform float uFlowSpeed;
        uniform float uSubmergedFrac;
        uniform float uFlowMode; // 0=hex-to-round stream/cascade, 1=plunge collar, 2=floor geyser, 3=doorway surge, 4=exterior suction vortex, 5=hex aperture core
        uniform float uHasSceneTex;
        uniform float uOutputSrgb;

        uniform sampler2D uWaterNormalMap;
        uniform sampler2D uCausticTex;
        uniform samplerCube uEnvMap;
        uniform sampler2D uSceneTex;

        out vec4 fragColor;

        void main() {
            vec3 N = normalize(vNormal);
            vec3 V = normalize(uCamPos - vWorldPos);
            if (dot(N, V) < 0.0) N = -N;

            // High-speed directional scrolling normal & Voronoi aeration streaks
            float scrollY = uTime * (2.15 + uFlowSpeed * 0.58);
            vec2 streakUv1;
            vec2 streakUv2;
            if (uFlowMode > 4.5) {
                // Mode 5: Head-on translucent hex aperture core — rushing swirling radial surge!
                float ang = vUv.x * 6.283185;
                vec2 radDir = vec2(cos(ang), sin(ang));
                vec2 coreUv = radDir * (vUv.y * 1.35);
                float swirlA = uTime * 0.55;
                mat2 rot = mat2(cos(swirlA), -sin(swirlA), sin(swirlA), cos(swirlA));
                streakUv1 = rot * coreUv * 1.65 + vec2(0.0, -uTime * 1.45);
                streakUv2 = vec2(vUv.x * 6.0 - uTime * 0.65, vUv.y * 2.4 + scrollY * 0.72);
            } else if (uFlowMode > 3.5) {
                // Mode 4: Helical spiraling suction streaks accelerating FROM outer sea (v=0) INTO broken hex (v=1)
                float spiralU = vUv.x * 4.0 + vUv.y * 1.85 - uTime * 0.95;
                streakUv1 = vec2(spiralU, vUv.y * 2.2 - scrollY * 1.15);
                streakUv2 = vec2(spiralU * 1.65 + 0.31, vUv.y * 3.4 - scrollY * 1.65);
            } else if (uFlowMode > 0.5 && uFlowMode < 1.5) {
                streakUv1 = vec2(vUv.x * 4.5, vUv.y * 1.8 - scrollY * 0.72);
                streakUv2 = vec2(vUv.x * 6.2 + 0.37, vUv.y * 2.4 - scrollY * 1.48);
            } else {
                streakUv1 = vec2(vUv.x * 4.0, vUv.y * 1.75 - scrollY);
                streakUv2 = vec2(vUv.x * 7.0 + 0.37, vUv.y * 2.8 - scrollY * 1.52);
            }

            vec3 nMap1 = texture(uWaterNormalMap, streakUv1).xyz * 2.0 - 1.0;
            vec3 nMap2 = texture(uWaterNormalMap, streakUv2).xyz * 2.0 - 1.0;
            vec3 nBlend = nMap1 * 0.65 + nMap2 * 0.45;
            vec3 Nf = normalize(N + vec3(nBlend.x * 0.68, nBlend.y * 0.36, nBlend.x * 0.50));

            float foamCell1 = texture(uCausticTex, streakUv1).b;
            float foamCell2 = texture(uCausticTex, streakUv2).a;
            float ribbonStreaks = pow(clamp(foamCell1 * 0.65 + foamCell2 * 0.62, 0.0, 1.0), 1.38);

            float ndotv = clamp(dot(Nf, V), 0.0, 1.0);
            float fresnel = 0.08 + 0.92 * pow(1.0 - ndotv, 2.4);
            vec3 envRefl = pow(texture(uEnvMap, reflect(-V, Nf)).rgb, vec3(2.2));
            vec3 L = normalize(vec3(0.42, 0.84, 0.34));
            float spec = pow(max(dot(Nf, normalize(V + L)), 0.0), 140.0) * 3.8;

            // Live Screen-Space Scene Refraction (curves the reef & room through the churning water column!)
            vec2 screenUv = (vClipPos.xy / max(vClipPos.w, 0.0001)) * 0.5 + 0.5;
            vec2 refrOff = vec2(nBlend.x, nBlend.y) * ((uFlowMode > 3.5) ? 0.068 : 0.048);
            vec3 sceneRefr;
            if (uHasSceneTex > 0.5) {
                float rC = texture(uSceneTex, clamp(screenUv + refrOff * 0.86, 0.004, 0.996)).r;
                float gC = texture(uSceneTex, clamp(screenUv + refrOff * 1.00, 0.004, 0.996)).g;
                float bC = texture(uSceneTex, clamp(screenUv + refrOff * 1.16, 0.004, 0.996)).b;
                sceneRefr = vec3(rC, gC, bC);
            } else {
                sceneRefr = vec3(0.02, 0.28, 0.40);
            }

            // High-Contrast Backlit Optical Absorption Core so heavy ocean torrents read unmistakably against bright daylight!
            vec3 deepOceanCore = vec3(0.012, 0.24, 0.36);
            vec3 brightAqua = vec3(0.07, 0.62, 0.78);
            float coreMix = (uFlowMode > 4.5) ? 0.58 : ((uFlowMode > 3.5) ? 0.54 : 0.66);
            vec3 liquidBody = mix(sceneRefr * vec3(0.46, 0.84, 0.97), mix(deepOceanCore, brightAqua, ribbonStreaks * 0.76), coreMix);
            liquidBody = mix(liquidBody, envRefl * 1.15, fresnel * 0.46);

            // Mode-specific aeration, rim cavitation collars & organic Voronoi edge erosion
            float foamMask;
            float edgeAlpha;
            if (uFlowMode > 4.5) {
                // Mode 5: Translucent Rushing Hex Aperture Core (fills center with churning water + bright rim foam!)
                float hexRimFoam = smoothstep(0.62, 0.98, vUv.y);
                float centerSurge = (1.0 - vUv.y * 0.55) * ribbonStreaks;
                foamMask = clamp(hexRimFoam * 0.86 + centerSurge * 0.68, 0.0, 1.0);
                float subFade = 1.0 - smoothstep(0.78, 0.99, uSubmergedFrac) * 0.45;
                edgeAlpha = clamp(0.62 + foamMask * 0.30 + fresnel * 0.16, 0.54, 0.92) * subFade;
            } else if (uFlowMode > 3.5) {
                // Mode 4: Exterior Ocean Suction Funnel (soft fade at outer mouth -> roaring frothy cavitation at hex rim!)
                float mouthFade = smoothstep(0.0, 0.34, vUv.y);
                float throatCavitation = smoothstep(0.64, 0.98, vUv.y);
                float spiralStreak = smoothstep(0.28, 0.78, ribbonStreaks * (0.55 + vUv.y * 0.65));
                foamMask = clamp(throatCavitation * 0.86 + spiralStreak * 0.62, 0.0, 1.0);
                edgeAlpha = mouthFade * (0.34 + throatCavitation * 0.48 + spiralStreak * 0.30 + fresnel * 0.22);
            } else if (uFlowMode > 0.5 && uFlowMode < 1.5) {
                // Mode 1: Horizontal Plunge-Pool Foaming Splash Collar
                float innerCore = 1.0 - smoothstep(0.05, 0.74, vUv.y);
                float outerFeather = 1.0 - smoothstep(0.54, 0.98, vUv.y * (0.78 + foamCell2 * 0.45));
                foamMask = smoothstep(0.16, 0.70, innerCore * 0.90 + ribbonStreaks * 0.78);
                edgeAlpha = outerFeather * smoothstep(0.0, 0.14, vUv.y) * (0.58 + foamMask * 0.38);
            } else if (uFlowMode > 1.5 && uFlowMode < 2.5) {
                // Mode 2: 1F Floor-Breach Upwelling Geyser Dome
                float crestFoam = smoothstep(0.26, 0.78, vUv.y) * (1.0 - smoothstep(0.76, 0.98, vUv.y));
                foamMask = smoothstep(0.20, 0.76, ribbonStreaks * 0.86 + crestFoam * 0.78);
                edgeAlpha = smoothstep(0.02, 0.14, vUv.y) * smoothstep(1.0, 0.76, vUv.y) * (0.56 + foamMask * 0.38 + fresnel * 0.20);
            } else if (uFlowMode > 2.5) {
                // Mode 3: Doorway Dam-Break Hydraulic Bore Surge
                float crestLead = smoothstep(0.08, 0.34, vUv.y) * (1.0 - smoothstep(0.45, 0.95, vUv.y));
                float sideMask = smoothstep(0.02, 0.20, vUv.x) * smoothstep(0.02, 0.20, 1.0 - vUv.x);
                foamMask = smoothstep(0.18, 0.74, crestLead * 0.95 + ribbonStreaks * 0.74);
                edgeAlpha = sideMask * smoothstep(0.0, 0.12, vUv.y) * smoothstep(1.0, 0.72, vUv.y) * (0.56 + foamMask * 0.40);
            } else {
                // Mode 0: Hex-Locked 360° Volumetric Wall Jet & Ceiling Hex Cascade!
                float plungeBase = smoothstep(0.68, 0.98, vUv.y);
                float rimShear = (1.0 - smoothstep(0.0, 0.16, vUv.y)) * 0.70;
                float shoulderFoam = pow(1.0 - ndotv, 1.7) * 0.56;
                foamMask = smoothstep(0.32, 0.84, ribbonStreaks * 0.85 + plungeBase * 0.88 + rimShear + shoulderFoam);
                float topBottomFade = smoothstep(0.0, 0.03, vUv.y) * smoothstep(1.0, 0.88, vUv.y);
                float subFade = 1.0 - smoothstep(0.72, 0.98, uSubmergedFrac);
                edgeAlpha = (0.58 + foamMask * 0.34 + fresnel * 0.24) * topBottomFade * subFade;
            }

            vec3 col = mix(liquidBody, vec3(0.92, 0.98, 1.0), foamMask * 0.82);
            col += vec3(1.10, 1.28, 1.36) * spec;

            if (uOutputSrgb > 0.5) {
                vec3 m = col / (col + vec3(1.0));
                col = pow(m, vec3(1.0 / 2.2));
            }
            fragColor = vec4(col, clamp(edgeAlpha, 0.0, 0.94));
        }
    """

    // =========================================================================
    // 4C. LIVING OVERHEAD 3D OCEAN SURFACE CANOPY (SNELL'S WINDOW + TIR WAVES)
    // =========================================================================
    const val OCEAN_CANOPY_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 2) in vec2 aUv;

        uniform mat4 uMvp;
        uniform mat4 uModel;
        uniform float uTime;

        out vec3 vWorldPos;
        out vec2 vUv;

        void main() {
            vec4 world = uModel * vec4(aPos, 1.0);
            float swell1 = sin(world.x * 0.16 + world.z * 0.11 + uTime * 1.15) * 0.55;
            float swell2 = cos(world.x * 0.10 - world.z * 0.19 - uTime * 0.92) * 0.42;
            world.y += swell1 + swell2;
            vWorldPos = world.xyz;
            vUv = aUv;
            gl_Position = uMvp * vec4(aPos.x, world.y - uModel[3][1], aPos.z, 1.0);
        }
    """

    const val OCEAN_CANOPY_FRAGMENT = """#version 300 es
        precision highp float;

        in vec3 vWorldPos;
        in vec2 vUv;

        uniform vec3 uCamPos;
        uniform float uTime;
        uniform float uOutputSrgb;

        uniform sampler2D uWaterNormalMap;
        uniform sampler2D uCausticTex;

        out vec4 fragColor;

        void main() {
            vec2 wUv1 = vWorldPos.xz * 0.045 + vec2(uTime * 0.025, -uTime * 0.018);
            vec2 wUv2 = vWorldPos.xz * 0.082 + vec2(-uTime * 0.022, uTime * 0.031);
            vec3 n1 = texture(uWaterNormalMap, wUv1).xyz * 2.0 - 1.0;
            vec3 n2 = texture(uWaterNormalMap, wUv2).xyz * 2.0 - 1.0;
            vec3 N = normalize(vec3((n1.x + n2.x) * 0.32, -1.0, (n1.y + n2.y) * 0.32));

            // View vector from underwater camera UP toward the ocean surface
            vec3 toSurface = normalize(vWorldPos - uCamPos);
            float cosUp = clamp(dot(toSurface, -N), 0.0, 1.0);

            // Physical Snell's Window: critical angle in seawater is 48.6° (cos ~ 0.66)!
            float snellWindow = smoothstep(0.54, 0.78, cosUp);
            float sunCore = pow(smoothstep(0.76, 0.995, cosUp), 2.2);

            float causticShimmer = texture(uCausticTex, vWorldPos.xz * 0.065 + vec2(uTime * 0.04, -uTime * 0.03)).r;
            // Inside Snell's Window: luminous golden-aqua sunlit sky refracting through waves
            vec3 skyRefract = mix(vec3(0.18, 0.88, 0.96), vec3(1.25, 1.38, 1.28), sunCore * 0.78 + causticShimmer * 0.28);
            // Outside Snell's Window: silver-teal Total Internal Reflection rolling ocean swells
            vec3 tirMirror = mix(vec3(0.02, 0.24, 0.35), vec3(0.12, 0.56, 0.66), clamp(n1.x * 0.5 + 0.5, 0.0, 1.0));
            tirMirror += vec3(0.16, 0.62, 0.74) * causticShimmer * 0.35;

            vec3 col = mix(tirMirror, skyRefract, snellWindow);

            // Radial horizon fade so overhead wave surface melts seamlessly into the 360° procedural ocean dome
            float distXZ = length(vWorldPos.xz - uCamPos.xz);
            float alpha = (1.0 - smoothstep(32.0, 88.0, distXZ)) * (0.62 + snellWindow * 0.26);

            if (uOutputSrgb > 0.5) {
                vec3 m = col / (col + vec3(1.0));
                col = pow(m, vec3(1.0 / 2.2));
            }
            fragColor = vec4(col, alpha);
        }
    """

    // =========================================================================
    // 5. VOLUMETRIC ADDITIVE LIGHT BEAMS (DRONE SCANNERS & OCEAN GOD-RAYS)
    // =========================================================================
    const val VOLUMETRIC_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;

        uniform mat4 uMvp;
        uniform mat4 uModel;
        uniform mat3 uNormalMat;

        out vec3 vWorldPos;
        out vec3 vNormal;
        out vec2 vUv;

        void main() {
            vec4 world = uModel * vec4(aPos, 1.0);
            vWorldPos = world.xyz;
            vNormal = normalize(uNormalMat * aNormal);
            vUv = aUv;
            gl_Position = uMvp * vec4(aPos, 1.0);
        }
    """

    const val VOLUMETRIC_FRAGMENT = """#version 300 es
        precision highp float;

        in vec3 vWorldPos;
        in vec3 vNormal;
        in vec2 vUv;

        uniform vec3 uCamPos;
        uniform vec4 uBeamColor;
        uniform float uTime;
        uniform float uUseCaustics;
        uniform sampler2D uCausticTex;

        out vec4 fragColor;

        void main() {
            vec3 N = normalize(vNormal);
            vec3 V = normalize(uCamPos - vWorldPos);
            float edgeFade = pow(abs(dot(N, V)), 1.55);
            float axialFade = smoothstep(1.0, 0.04, vUv.y) * smoothstep(0.0, 0.14, vUv.y);
            float beamMod = 1.0;
            vec3 col = uBeamColor.rgb;
            if (uUseCaustics > 0.5) {
                // Shimmering animated underwater caustic curtains rippling down each volumetric sun shaft!
                vec2 sUv1 = vec2(vUv.x * 2.2 + vWorldPos.z * 0.05, vUv.y * 0.55 - uTime * 0.085);
                vec2 sUv2 = vec2(vUv.x * 3.6 - vWorldPos.x * 0.04, vUv.y * 0.85 - uTime * 0.055);
                float c1 = texture(uCausticTex, sUv1).r;
                float c2 = texture(uCausticTex, sUv2).g;
                float ribbon = smoothstep(0.12, 0.88, c1 * 0.60 + c2 * 0.55);
                beamMod = 0.55 + ribbon * 1.15;
                // Warm golden-aqua sunlight near surface tapering to luminous turquoise below
                col = mix(col, vec3(0.88, 1.08, 0.96), smoothstep(0.65, 0.10, vUv.y) * 0.45);
            }
            float alpha = uBeamColor.a * edgeFade * axialFade * beamMod;
            fragColor = vec4(col, clamp(alpha, 0.0, 0.75));
        }
    """

    // =========================================================================
    // 5B. GPU-DRIVEN 3D DRIFTING SUNLIT MARINE SNOW & PLANKTON MOTES
    // =========================================================================
    const val MARINE_SNOW_VERTEX = """#version 300 es
        precision highp float;

        layout(location = 0) in vec4 aSeed; // x = lateralOffset, y = height, z = zWrapOffset, w = sizeAndPhase

        uniform mat4 uVp;
        uniform vec3 uCamPos;
        uniform float uTime;
        uniform float uViewportHeight;

        out float vSparkle;
        out float vDepthFade;

        void main() {
            float phase = aSeed.w * 6.283185;
            float wrapSpan = 64.0;
            float relZ = mod(aSeed.z - uCamPos.z + wrapSpan * 0.5, wrapSpan) - wrapSpan * 0.5;
            float wz = uCamPos.z + relZ;
            float wx = aSeed.x + sin(uTime * 0.55 + phase + wz * 0.12) * 1.35;
            float wy = aSeed.y + sin(uTime * 0.42 + phase * 1.7) * 0.65;

            vec3 worldPos = vec3(wx, wy, wz);
            vec4 clip = uVp * vec4(worldPos, 1.0);
            gl_Position = clip;

            float dist = max(length(worldPos - uCamPos), 1.0);
            float basePx = (0.042 + fract(aSeed.w * 7.31) * 0.045) * (uViewportHeight * 0.92) / dist;
            gl_PointSize = clamp(basePx, 2.0, 11.5);

            vSparkle = 0.45 + 0.55 * pow(0.5 + 0.5 * sin(uTime * 2.4 + phase * 3.1), 2.0);
            vDepthFade = smoothstep(38.0, 12.0, dist) * smoothstep(1.5, 4.2, dist);
        }
    """

    const val MARINE_SNOW_FRAGMENT = """#version 300 es
        precision mediump float;

        in float vSparkle;
        in float vDepthFade;

        out vec4 fragColor;

        void main() {
            vec2 p = gl_PointCoord - vec2(0.5);
            float r2 = dot(p, p);
            if (r2 > 0.25) discard;
            float disc = smoothstep(0.25, 0.02, r2);
            vec3 moteCol = mix(vec3(0.45, 0.98, 1.04), vec3(1.15, 1.08, 0.85), vSparkle * 0.55);
            float alpha = disc * vDepthFade * (0.28 + vSparkle * 0.42);
            fragColor = vec4(moteCol, alpha);
        }
    """

    // =========================================================================
    // 6. DEPTH-BASED SSAO + MULTI-SCALE SILKY BLOOM + FXAA 3.11 + ACES COMPOSITE
    // =========================================================================
    const val POST_VERTEX = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 2) in vec2 aUv;
        out vec2 vUv;
        void main() {
            vUv = aUv;
            gl_Position = vec4(aPos.xy, 0.0, 1.0);
        }
    """

    const val POST_SSAO_FRAGMENT = """#version 300 es
        precision highp float;

        in vec2 vUv;
        uniform sampler2D uDepthTex;
        uniform vec2 uInvRes;
        uniform float uNear;
        uniform float uFar;
        uniform float uUltraQuality;

        out vec4 fragColor;

        float linearizeDepth(float d) {
            float z = d * 2.0 - 1.0;
            return (2.0 * uNear * uFar) / max(uFar + uNear - z * (uFar - uNear), 0.0001);
        }

        void main() {
            float rawD = texture(uDepthTex, vUv).r;
            if (rawD >= 0.9992) {
                fragColor = vec4(1.0, 1.0, 1.0, 1.0);
                return;
            }
            float centerZ = linearizeDepth(rawD);
            // Fade SSAO gracefully out past 32m so open ocean horizon stays luminous and clean
            float distFade = 1.0 - smoothstep(20.0, 36.0, centerZ);
            if (distFade <= 0.01) {
                fragColor = vec4(1.0, 1.0, 1.0, 1.0);
                return;
            }

            float igNoise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
            float ang = igNoise * 6.2831853;
            float ca = cos(ang);
            float sa = sin(ang);
            mat2 rot = mat2(ca, -sa, sa, ca);

            float radiusPx = clamp(24.0 / max(centerZ, 0.9), 3.0, 20.0);
            const vec2 dirs[8] = vec2[8](
                vec2( 0.85,  0.32), vec2(-0.78,  0.48), vec2( 0.22, -0.92), vec2(-0.34, -0.82),
                vec2( 0.42,  0.44), vec2(-0.46, -0.22), vec2( 0.56, -0.34), vec2(-0.24,  0.58)
            );

            int taps = (uUltraQuality > 0.5) ? 8 : 4;
            float occ = 0.0;
            float bias = 0.035 + centerZ * 0.008;
            float maxRange = 0.75 + centerZ * 0.08;

            for (int i = 0; i < 8; i++) {
                if (i >= taps) break;
                vec2 off = (rot * dirs[i]) * (radiusPx * uInvRes);
                float sampleD = texture(uDepthTex, clamp(vUv + off, 0.002, 0.998)).r;
                float sampleZ = linearizeDepth(sampleD);
                float dz = centerZ - sampleZ;
                float rangeCheck = smoothstep(maxRange, 0.0, abs(dz));
                if (dz > bias && dz < maxRange) {
                    occ += rangeCheck * smoothstep(bias, bias + 0.35, dz);
                }
            }
            float ao = 1.0 - (occ / float(taps)) * 0.62 * distFade;
            fragColor = vec4(vec3(clamp(ao, 0.38, 1.0)), 1.0);
        }
    """

    const val POST_SSAO_BLUR_FRAGMENT = """#version 300 es
        precision highp float;

        in vec2 vUv;
        uniform sampler2D uSsaoTex;
        uniform sampler2D uDepthTex;
        uniform vec2 uTexelStep;

        out vec4 fragColor;

        void main() {
            float cD = texture(uDepthTex, vUv).r;
            float sum = texture(uSsaoTex, vUv).r * 0.32;
            float wSum = 0.32;

            for (int i = -2; i <= 2; i++) {
                if (i == 0) continue;
                vec2 suv = clamp(vUv + uTexelStep * float(i) * 1.4, 0.002, 0.998);
                float sD = texture(uDepthTex, suv).r;
                float edgeW = exp(-abs(sD - cD) * 420.0);
                float spatialW = (abs(i) == 1) ? 0.22 : 0.12;
                float w = spatialW * edgeW;
                sum += texture(uSsaoTex, suv).r * w;
                wSum += w;
            }
            float res = sum / max(wSum, 0.001);
            fragColor = vec4(res, res, res, 1.0);
        }
    """

    const val POST_BRIGHT_PASS_FRAGMENT = """#version 300 es
        precision mediump float;
        in vec2 vUv;
        uniform sampler2D uSceneTex;
        uniform float uThreshold;
        out vec4 fragColor;
        void main() {
            vec3 c = texture(uSceneTex, vUv).rgb;
            float luma = dot(c, vec3(0.2126, 0.7152, 0.0722));
            float soft = smoothstep(uThreshold, uThreshold + 0.55, luma);
            fragColor = vec4(min(c * soft, vec3(3.2)), 1.0);
        }
    """

    const val POST_BLUR_FRAGMENT = """#version 300 es
        precision mediump float;
        in vec2 vUv;
        uniform sampler2D uInputTex;
        uniform vec2 uTexelStep;
        out vec4 fragColor;
        void main() {
            vec3 sum = texture(uInputTex, vUv).rgb * 0.227027;
            sum += texture(uInputTex, vUv + uTexelStep * 1.384615).rgb * 0.316216;
            sum += texture(uInputTex, vUv - uTexelStep * 1.384615).rgb * 0.316216;
            sum += texture(uInputTex, vUv + uTexelStep * 3.230769).rgb * 0.070270;
            sum += texture(uInputTex, vUv - uTexelStep * 3.230769).rgb * 0.070270;
            fragColor = vec4(sum, 1.0);
        }
    """

    const val POST_COMPOSITE_FRAGMENT = """#version 300 es
        precision highp float;
        in vec2 vUv;
        uniform sampler2D uSceneTex;
        uniform sampler2D uBloomTex;
        uniform sampler2D uBloomWideTex;
        uniform sampler2D uSsaoTex;
        uniform vec2 uInvRes;
        uniform float uBloomStrength;
        uniform float uHasWideBloom;
        uniform float uSsaoStrength;
        uniform float uSubmerged;
        uniform float uTime;
        out vec4 fragColor;

        float luma(vec3 c) {
            return dot(c, vec3(0.299, 0.587, 0.114));
        }

        // Fast, razor-clean FXAA 3.11 edge smoothing eliminating jagged mullions, weapon rails & distant pillars
        vec3 sampleFxaa(vec2 uv) {
            vec3 rgbM  = texture(uSceneTex, uv).rgb;
            vec3 rgbNW = texture(uSceneTex, uv + vec2(-1.0, -1.0) * uInvRes).rgb;
            vec3 rgbNE = texture(uSceneTex, uv + vec2( 1.0, -1.0) * uInvRes).rgb;
            vec3 rgbSW = texture(uSceneTex, uv + vec2(-1.0,  1.0) * uInvRes).rgb;
            vec3 rgbSE = texture(uSceneTex, uv + vec2( 1.0,  1.0) * uInvRes).rgb;

            float lM  = luma(rgbM);
            float lNW = luma(rgbNW);
            float lNE = luma(rgbNE);
            float lSW = luma(rgbSW);
            float lSE = luma(rgbSE);

            float lMin = min(lM, min(min(lNW, lNE), min(lSW, lSE)));
            float lMax = max(lM, max(max(lNW, lNE), max(lSW, lSE)));
            float contrast = lMax - lMin;
            if (contrast < max(0.038, lMax * 0.125)) return rgbM;

            vec2 dir = vec2(
                -((lNW + lNE) - (lSW + lSE)),
                ((lNW + lSW) - (lNE + lSE))
            );
            float dirReduce = max((lNW + lNE + lSW + lSE) * 0.03125, 0.0078125);
            float rcpDirMin = 1.0 / (min(abs(dir.x), abs(dir.y)) + dirReduce);
            dir = clamp(dir * rcpDirMin, vec2(-6.0), vec2(6.0)) * uInvRes;

            vec3 rgbA = 0.5 * (
                texture(uSceneTex, uv + dir * (1.0 / 3.0 - 0.5)).rgb +
                texture(uSceneTex, uv + dir * (2.0 / 3.0 - 0.5)).rgb
            );
            vec3 rgbB = rgbA * 0.5 + 0.25 * (
                texture(uSceneTex, uv + dir * -0.5).rgb +
                texture(uSceneTex, uv + dir *  0.5).rgb
            );
            float lB = luma(rgbB);
            return (lB < lMin || lB > lMax) ? rgbA : rgbB;
        }

        vec3 acesFilm(vec3 x) {
            float a = 2.51;
            float b = 0.03;
            float c = 2.43;
            float d = 0.59;
            float e = 0.14;
            return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
        }

        void main() {
            vec2 uv = vUv;
            vec3 hdr;
            if (uSubmerged > 0.5) {
                vec2 w1 = vec2(sin(uv.y * 15.0 + uTime * 2.8) * 0.0052, cos(uv.x * 13.0 - uTime * 2.3) * 0.0042);
                vec2 w2 = vec2(cos(uv.y * 29.0 - uTime * 4.2) * 0.0020, sin(uv.x * 24.0 + uTime * 3.6) * 0.0018);
                uv = clamp(uv + w1 + w2, 0.003, 0.997);
                vec2 radial = (uv - vec2(0.5)) * 0.0042;
                hdr = vec3(
                    texture(uSceneTex, clamp(uv + radial, 0.002, 0.998)).r,
                    sampleFxaa(uv).g,
                    texture(uSceneTex, clamp(uv - radial, 0.002, 0.998)).b
                );
            } else {
                hdr = sampleFxaa(uv);
            }

            // Apply smooth depth-based SSAO contact shadows (preserves bright emissives & ocean sky)
            if (uSsaoStrength > 0.01) {
                float ao = texture(uSsaoTex, uv).r;
                float l = luma(hdr);
                float emissiveProtect = smoothstep(0.85, 1.65, l);
                hdr *= mix(mix(1.0, ao, uSsaoStrength), 1.0, emissiveProtect);
            }

            // Silky multi-scale bloom (tight sparkle + wide Hollywood aquatic halo on Ultra)
            vec3 bloom = texture(uBloomTex, uv).rgb;
            if (uHasWideBloom > 0.5) {
                bloom = bloom * 0.56 + texture(uBloomWideTex, uv).rgb * 0.72;
            }
            vec3 combined = hdr + bloom * uBloomStrength;

            if (uSubmerged > 0.5) {
                float topGlow = smoothstep(0.15, 0.95, vUv.y);
                combined = combined * vec3(0.60, 1.00, 1.10) + vec3(0.018, 0.095, 0.125) * (0.42 + topGlow * 0.92);
            }

            // Hyper-Vibrant Sunlit Tropical Reef ACES Filmic Grade + crisp saturation vibrancy
            vec3 mapped = acesFilm(combined * 1.22);
            float lum = luma(mapped);
            mapped = clamp(mix(vec3(lum), mapped, 1.14), 0.0, 1.0);
            vec3 srgb = pow(mapped, vec3(1.0 / 2.2));

            // Gentle photographic vignette
            float dist = length(vUv - vec2(0.5));
            srgb *= smoothstep(1.12, 0.44, dist * 0.52);

            // Subtle 1/255 interleaved micro-dithering to eliminate 8-bit ocean sky gradient banding
            float dither = (fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5) / 255.0;
            fragColor = vec4(clamp(srgb + vec3(dither), 0.0, 1.0), 1.0);
        }
    """
}
