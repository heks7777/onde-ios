package com.metrolist.shared.ui.theme

import kotlin.math.cos
import kotlin.math.sin

internal class BubbleCloud {
    class Bubble(val index: Int) {
        val seed = (index * .618034f) % 1f
        val theta = index * 2.399963f
        var x = 0f
        var y = 0f
        var radius = 0f
        var opacity = 0f
        var spray = 0f
        var power = 0f
        var age = 1f
    }

    val drops = List(42) { Bubble(it) }
    var time = 0f
    var bass = 0f
    var bursts = 0
    private var cooldown = 0f

    fun step(dt: Float, attack: Float, low: Float) {
        time += dt
        cooldown -= dt
        bass += (low - bass) * minOf(1f, 16f * dt)
        if (attack > .18f && cooldown <= 0f) {
            bursts++
            cooldown = .19f
            for (b in drops) {
                if (b.age < .31f || (b.index * 37 + bursts * 17) % 100 > 42 + 50 * attack) continue
                b.age = -.055f * b.seed
                b.power = attack
            }
        }
        for (b in drops) {
            b.age += dt
            val age = maxOf(0f, b.age)
            val pop = .11f + .085f * b.seed
            val launch = minOf(1f, age / pop)
            val reform = ((age - pop - .04f) / .32f).coerceIn(0f, 1f)
            val smooth = reform * reform * (3f - 2f * reform)
            val blast = launch * (2f - launch) * (1f - smooth)
            val angle = b.theta + .32f * time + .18f * sin(b.theta + time * .8f)
            val depth = .5f + .5f * sin(time * .92f + b.index * 5.18f)
            val home = .28f + .36f * depth + .075f * sin(2f * time + b.theta)
            val distance = home + (.24f + .21f * b.power) * blast + .06f * bass
            b.x = distance * cos(angle)
            b.y = distance * sin(angle) - .08f * blast + .04f * sin(1.7f * time + b.index)
            b.spray = ((age - pop) / .22f).coerceIn(0f, 1f)
            val intact = age < pop
            val size = if (intact) 1f + .35f * launch else smooth
            b.radius = (.04f + .205f * b.seed * b.seed * b.seed) * size * (1f + .28f * bass)
            b.opacity = (.60f + .40f * b.seed) * if (intact) 1f else smooth
        }
    }

    init { step(0f, 0f, 0f) }
}
