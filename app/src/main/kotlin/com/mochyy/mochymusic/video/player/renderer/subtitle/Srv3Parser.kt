// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.renderer.subtitle

data class Srv3Run(val text: String = "")
data class Srv3Paragraph(
    val startMs: Long = 0L,
    val durationMs: Long = 0L,
    val runs: List<Srv3Run> = emptyList(),
)

fun parseSrv3Document(xml: String): List<Srv3Paragraph> = emptyList()
