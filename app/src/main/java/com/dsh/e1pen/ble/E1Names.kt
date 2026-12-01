package com.dsh.e1pen.ble

/**
 * 设备名候选规则：优先用广播里的 0x1910 服务判断，名字只作为兜底。
 * E1/S1/E2/S2 常见名称形如 "E1-1234"、"Sogou E1"、"搜狗AI录音笔E1"。
 */
object E1Names {
    private val rx = Regex(
        "(?i)(^|[\\s\\-_])(E1|S1|E2|S2)([\\s\\-_]|$)|sogou|搜狗|录音笔"
    )

    fun candidate(name: String?): Boolean = name != null && rx.containsMatchIn(name)
}
