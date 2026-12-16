package com.watermark.camera.data.collage

enum class CollageFrame(val label: String) { PLAIN("纯拼图"), DAILY("简洁日报"), FORMAL("正式汇报") }
data class CollageHeading(val title: String = "", val project: String = "", val note: String = "", val date: String = "")
