package com.h4.maze4d.gen;

/**
 * 锚点（天然路口标记）。
 *
 * <p>坐标约定：x / z 是这个锚点 2×2 地板的西北角（最小 x、最小 z），
 * 与 {@link MazeGen} 的 forbiddenAnchorPositions 编码一致。
 * 中央锚点恒为每层 anchors().get(0)，坐标固定在平台中心格。</p>
 *
 * <p><b>openMask</b>：该锚点四个方向中「紧邻的 2 格走廊地面都非墙」的方向集合，
 * 位序与 Minecraft 偏航正方向一致：</p>
 * <ul>
 *   <li>bit0 = +Z（南，yaw 0°）</li>
 *   <li>bit1 = -X（西，yaw 90°）</li>
 *   <li>bit2 = -Z（北，yaw 180°）</li>
 *   <li>bit3 = +X（东，yaw 270°）</li>
 * </ul>
 * 于是 bitCount(openMask) 就是开放方向数：4 = 十字、3 = 丁字、2 = 拐角（含直通）。
 * 主线（SelectionManager）拿它把视角吸附到「真正能走的方向」。
 *
 * <p>「只能四维传送进入的区域」由 {@link MazeLayer#anchorRegion(int)} 表达：
 * 每个区域的锚点都属于一个与其他区域步行不连通的 region。</p>
 *
 * @param x 西北角 x
 * @param z 西北角 z
 * @param center 是否中央锚点
 * @param openMask 通行方向掩码（bit0 南 / bit1 西 / bit2 北 / bit3 东）
 */
public record Anchor(int x, int z, boolean center, int openMask) {
    /** 掩码只允许低 4 位，出界直接拒绝，避免主线拿脏数据去吸附。 */
    public Anchor {
        if (openMask < 0 || openMask > 0xF) {
            throw new IllegalArgumentException("openMask 必须是 0..15，收到 " + openMask);
        }
    }

    /** 兼容三参写法：openMask 默认 15（四向全开），仅给「还不知道朝向」的外部调用兜底。 */
    public Anchor(int x, int z, boolean center) {
        this(x, z, center, 0xF);
    }

    /** 开放方向数：4 = 十字、3 = 丁字、2 = 拐角（含直通）。 */
    public int openCount() {
        return Integer.bitCount(openMask);
    }

    /** 某个方向是否开放（bit 见类注释）。 */
    public boolean isOpen(int bit) {
        return (openMask & (1 << bit)) != 0;
    }
}
