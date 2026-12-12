package com.h4.maze4d.core;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * 迷宫会话的落盘数据（存于维度 DimensionDataStorage，id = "maze4d"）。
 * 只存元数据：12 层迷宫与连接映射表可由 seed 确定性重建，无需落盘。
 */
public class Maze4DState extends SavedData {
	/** 返回点打包（RecordCodecBuilder group 上限 16 字段） */
	public record ReturnInfo(boolean has, double x, double y, double z, String dim) {
		public static final Codec<ReturnInfo> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.BOOL.fieldOf("has").forGetter(ReturnInfo::has),
				Codec.DOUBLE.fieldOf("x").forGetter(ReturnInfo::x),
				Codec.DOUBLE.fieldOf("y").forGetter(ReturnInfo::y),
				Codec.DOUBLE.fieldOf("z").forGetter(ReturnInfo::z),
				Codec.STRING.fieldOf("dim").forGetter(ReturnInfo::dim)
		).apply(i, ReturnInfo::new));
	}

	public boolean valid;
	public int minX, minZ, platformY;
	public int size = 32;
	public long seed;
	public int exitLayer;
	public int currentLayer;
	public ReturnInfo ret = new ReturnInfo(false, 0, 0, 0, "minecraft:overworld");
	public String mode = "easy";
	public boolean assistUsed;
	public boolean assistOn = true;
	public List<long[]> visited = new ArrayList<>();   // 每层 16 个 long 的足迹位图
	public List<long[]> seen = new ArrayList<>();      // 每层视线揭示位图
	public List<Integer> completed = new ArrayList<>();
	public List<MazeSession.Link> links = new ArrayList<>();

	public Maze4DState() {
		for (int i = 0; i < MazeSession.LAYER_COUNT; i++) {
			visited.add(new long[16]);
		}
	}

	public Maze4DState(boolean valid, int minX, int minZ, int platformY, int size, long seed, int exitLayer, int currentLayer,
					   ReturnInfo ret, String mode, boolean assistUsed, boolean assistOn,
					   List<long[]> visited, List<long[]> seen, List<Integer> completed, List<MazeSession.Link> links) {
		this.valid = valid;
		this.minX = minX;
		this.minZ = minZ;
		this.platformY = platformY;
		this.size = size;
		this.seed = seed;
		this.exitLayer = exitLayer;
		this.currentLayer = currentLayer;
		this.ret = ret;
		this.mode = mode;
		this.assistUsed = assistUsed;
		this.assistOn = assistOn;
		this.visited = visited;
		this.seen = seen;
		this.completed = completed;
		this.links = links;
	}

	public static final Codec<long[]> LONG_VEC = Codec.LONG.listOf().xmap(
			list -> {
				long[] a = new long[list.size()];
				for (int i = 0; i < a.length; i++) a[i] = list.get(i);
				return a;
			},
			vec -> {
				List<Long> l = new ArrayList<>(vec.length);
				for (long v : vec) l.add(v);
				return l;
			});

	public static final Codec<Maze4DState> CODEC = RecordCodecBuilder.create(inst -> inst.group(
			Codec.BOOL.fieldOf("valid").forGetter(s -> s.valid),
			Codec.INT.fieldOf("minX").forGetter(s -> s.minX),
			Codec.INT.fieldOf("minZ").forGetter(s -> s.minZ),
			Codec.INT.fieldOf("platformY").forGetter(s -> s.platformY),
			Codec.INT.optionalFieldOf("size", 32).forGetter(s -> s.size),
			Codec.LONG.fieldOf("seed").forGetter(s -> s.seed),
			Codec.INT.optionalFieldOf("exitLayer", 0).forGetter(s -> s.exitLayer),
			Codec.INT.fieldOf("currentLayer").forGetter(s -> s.currentLayer),
			ReturnInfo.CODEC.optionalFieldOf("ret", new ReturnInfo(false, 0, 0, 0, "minecraft:overworld")).forGetter(s -> s.ret),
			Codec.STRING.optionalFieldOf("mode", "easy").forGetter(s -> s.mode),
			Codec.BOOL.optionalFieldOf("assistUsed", false).forGetter(s -> s.assistUsed),
			Codec.BOOL.optionalFieldOf("assistOn", true).forGetter(s -> s.assistOn),
			LONG_VEC.listOf().optionalFieldOf("visited", List.of()).forGetter(s -> s.visited),
			LONG_VEC.listOf().optionalFieldOf("seen", List.of()).forGetter(s -> s.seen),
			Codec.INT.listOf().optionalFieldOf("completed", List.of()).forGetter(s -> s.completed),
			MazeSession.LINK_CODEC.listOf().optionalFieldOf("links", List.of()).forGetter(s -> s.links)
	).apply(inst, Maze4DState::new));

	public static final SavedDataType<Maze4DState> TYPE =
			new SavedDataType<>("maze4d", Maze4DState::new, CODEC, DataFixTypes.LEVEL);

	/** 从运行时会话同步字段 */
	public void loadFrom(MazeSession s) {
		this.valid = true;
		this.minX = s.minX;
		this.minZ = s.minZ;
		this.platformY = s.platformY;
		this.size = s.size;
		this.seed = s.seed;
		this.exitLayer = s.exitLayer * 16 + s.exitRegion;
		this.currentLayer = s.currentLayer;
		this.ret = (s.returnPos != null && s.returnDim != null)
				? new ReturnInfo(true, s.returnPos.x, s.returnPos.y, s.returnPos.z, s.returnDim.identifier().toString())
				: new ReturnInfo(false, 0, 0, 0, "minecraft:overworld");
		this.mode = (s.mode == MazeSession.Mode.HARD) ? "hard" : "easy";
		this.assistUsed = s.assistUsed;
		this.assistOn = s.assistOn;
		this.visited = new ArrayList<>();
		this.seen = new ArrayList<>();
		for (int i = 0; i < MazeSession.LAYER_COUNT; i++) {
			this.visited.add(s.visitedBits(i).clone());
			this.seen.add(s.seenBits(i).clone());
		}
		this.completed = new ArrayList<>();
		for (Long v : s.completedRegions) {
			this.completed.add(v.intValue());
		}
		this.links = new ArrayList<>(s.links);
	}
}
