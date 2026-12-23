const int shadowMapResolution = 2048; // [1024 1536 2048 3072 4096]
const float shadowDistance = 96.0; // [48.0 64.0 96.0 128.0 160.0]
const float shadowDistanceRenderMul = 1.0;
const float sunPathRotation = -28.0; // [-40.0 -34.0 -28.0 -20.0 -10.0 0.0]
const float shadowIntervalSize = 2.0;
const bool shadowHardwareFiltering = false;
const float ambientOcclusionLevel = 1.0;
const float wetnessHalflife = 200.0;
const float drynessHalflife = 90.0;
const float eyeBrightnessHalflife = 4.0;

#define SHADOW_SAMPLES 8 // [4 6 8 10 14 20]
#define AIR_STEPS 12 // [6 8 12 16 20 28]
#define AIR_THICKNESS 1.0 // [0.4 0.7 1.0 1.4 2.0]
#define NIGHT_LIGHT 1.0 // [0.6 0.8 1.0 1.2]
#define GLOW_STRENGTH 1.0 // [0.0 0.5 0.75 1.0 1.3 1.7]
#define REFLECTIONS
#define WAVING

/*
const int colortex0Format = RGBA16F;
const int colortex1Format = RGBA8;
const int colortex2Format = RGBA16;
const int colortex3Format = RGBA16F;
const int colortex4Format = RGBA8;
const int colortex5Format = RGBA16F;
const vec4 colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const vec4 colortex4ClearColor = vec4(1.0, 1.0, 1.0, 1.0);
*/
