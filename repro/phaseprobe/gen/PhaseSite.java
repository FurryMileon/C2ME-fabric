// SPDX-License-Identifier: LGPL-3.0-only
package gen.phaseprobe;

import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;

import static java.lang.constant.ConstantDescs.*;

record PhaseSite(String lane, String owner, String method, MethodTypeDesc type, int position, boolean directPos) {
    private static final String MC = "net/minecraft/";
    private static final String LEVEL = MC + "world/level/";
    private static final String CHUNK = LEVEL + "chunk/";
    private static final String GEN = LEVEL + "levelgen/";
    private static final String GENERATOR = CHUNK + "ChunkGenerator";
    private static final String NOISE_GENERATOR = GEN + "NoiseBasedChunkGenerator";
    private static final String LIGHT = MC + "server/level/ThreadedLevelLightEngine";
    private static final String LIGHT_BASE = LEVEL + "lighting/LevelLightEngine";
    static final ClassDesc ACCESS = cls(CHUNK + "ChunkAccess");
    static final ClassDesc POS = cls(LEVEL + "ChunkPos");
    private static final ClassDesc PROTO = cls(CHUNK + "ProtoChunk");
    private static final ClassDesc STATE = cls(GEN + "RandomState");
    private static final ClassDesc NOISE = cls(GEN + "NoiseChunk");
    private static final ClassDesc BLENDER = cls(GEN + "blending/Blender");
    private static final ClassDesc STRUCTURES = cls(LEVEL + "StructureManager");
    private static final ClassDesc REGION = cls(MC + "server/level/WorldGenRegion");
    private static final ClassDesc WORLD = cls(LEVEL + "WorldGenLevel");
    private static final ClassDesc BIOMES = cls(LEVEL + "biome/NoiseBiomeResolver");
    private static final ClassDesc FUTURE = cls("java/util/concurrent/CompletableFuture");
    private static final ClassDesc PROVIDER = cls(MC + "core/HolderGetter$Provider");
    private static final ClassDesc STRUCTURE_STATE = cls(CHUNK + "ChunkGeneratorStructureState");
    private static final ClassDesc TEMPLATES = cls(GEN + "structure/templatesystem/StructureTemplateManager");
    private static final ClassDesc KEY = cls(MC + "resources/ResourceKey");
    private static final ClassDesc SET = cls("java/util/Set");
    private static final ClassDesc MASK = cls(CHUNK + "CarvingMask");

    static final PhaseSite[] SITES = {
            site("terrain", NOISE_GENERATOR, "buildTerrain", ACCESS, ACCESS, BLENDER, STATE, STRUCTURES, REGION,
                    SET, cls(GEN + "NoiseSettings")),
            site("terrain.fill", GEN + "ChunkTerrainBuilder", "fillChunk", CD_void, ACCESS, NOISE, MASK),
            site("terrain.carve", NOISE_GENERATOR, "generateCarvingMask", MASK, ACCESS, BLENDER, STATE, REGION,
                    BIOMES, cls(LEVEL + "LevelHeightAccessor"), cls(GEN + "VerticalAnchor$Context")),
            // Includes column-only NoiseChunks constructed by getBaseColumn outside terrain as well.
            site("noise.create", NOISE_GENERATOR, "createNoiseChunk", NOISE, STATE,
                    cls(GEN + "densityfunction/DensityVolume"), cls(MC + "util/context/ContextMap")),
            site("biomes.noise", GENERATOR, "doCreateNoiseBiomes", CD_void, BLENDER, STATE, PROTO,
                    cls(CHUNK + "PalettedContainerFactory")),
            site("biomes.upscale", GENERATOR, "lambda$createBiomes$0", ACCESS, ACCESS, BIOMES, STATE),
            site("structures.starts_call", GENERATOR, "createStructures", FUTURE, PROVIDER, STRUCTURE_STATE,
                    STRUCTURES, ACCESS, TEMPLATES, KEY),
            site("structures.generate", GENERATOR, "createStructuresForSets", ACCESS, cls("java/util/List"),
                    PROVIDER, STRUCTURE_STATE, STRUCTURES, ACCESS, TEMPLATES, KEY),
            site("structures.references", GENERATOR, "createReferences", CD_void, WORLD, STRUCTURES, ACCESS),
            site("decoration", GENERATOR, "applyBiomeDecoration", CD_void, WORLD, ACCESS, STRUCTURES),
            site("decoration.structures", GEN + "structure/StructureStart", "placeInChunk", CD_void,
                    WORLD, STRUCTURES, cls(GENERATOR), cls(MC + "util/RandomSource"),
                    cls(GEN + "structure/BoundingBox"), POS),
            site("light.initialize_call", CHUNK + "status/ChunkStatusTasks", "initializeLight", FUTURE,
                    cls(CHUNK + "status/WorldGenContext"), cls(CHUNK + "status/ChunkStep"),
                    cls(MC + "util/StaticCache2D"), ACCESS),
            site("light.bind_sections", LIGHT, "lambda$initializeLight$0", CD_void, ACCESS, POS),
            site("light.source_chunk", LIGHT_BASE, "propagateLightSources", CD_void, POS),
            site("light.update_batch", LIGHT, "runUpdate", CD_void),
            site("light.propagate_batch", LIGHT_BASE, "runLightUpdates", CD_int)
    };

    private static PhaseSite site(String lane, String owner, String method, ClassDesc result, ClassDesc... args) {
        var type = MethodTypeDesc.of(result, args);
        var parameters = type.parameterList();
        int pos = parameters.indexOf(POS);
        if (pos >= 0) return new PhaseSite(lane, owner, method, type, pos, true);
        pos = parameters.indexOf(ACCESS);
        if (pos < 0) pos = parameters.indexOf(PROTO);
        return new PhaseSite(lane, owner, method, type, pos, false);
    }

    static ClassDesc cls(String internalName) {
        return ClassDesc.ofInternalName(internalName);
    }
}
