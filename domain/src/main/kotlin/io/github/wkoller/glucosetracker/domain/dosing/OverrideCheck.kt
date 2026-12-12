package io.github.wkoller.glucosetracker.domain.dosing

import io.github.wkoller.glucosetracker.domain.model.Slot
import io.github.wkoller.glucosetracker.domain.validation.InputValidator
import java.time.Instant

/** Something the user must confirm before a dose is recorded. */
sealed interface DosePrompt {
    data class AlreadyDosed(val at: Instant, val amount: Double) : DosePrompt
    data class NotPrescribedTime(val slot: Slot) : DosePrompt
    data class DifferentAmount(val prescribed: Double, val given: Double) : DosePrompt
    /** The amount is more than [InputValidator.LARGE_DOSE_UNITS] and more than the plan gives. */
    data class LargeAmount(val given: Double) : DosePrompt
}

object OverrideCheck {

    /** Prompts for recording a sliding-scale dose of [given] units, in the order they should be read. */
    fun forCorrection(advice: DoseAdvice, slot: Slot, given: Double): List<DosePrompt> {
        if (given <= 0.0) return emptyList()
        val prompts = mutableListOf<DosePrompt>()
        advice.alreadyDosed?.let { prompts += DosePrompt.AlreadyDosed(it.at, it.amount) }
        if (DoseNotice.NotPrescribedTime in advice.notices) {
            prompts += DosePrompt.NotPrescribedTime(slot)
        }
        if (given != advice.units.toDouble()) prompts += DosePrompt.DifferentAmount(advice.units.toDouble(), given)
        if (InputValidator.isLargeDose(given, advice.units.toDouble())) prompts += DosePrompt.LargeAmount(given)
        return prompts
    }

    /** Prompts for recording a fixed medicine given as [given] when the plan says [prescribed]. */
    fun forFixed(prescribed: Double, given: Double): List<DosePrompt> = buildList {
        if (given != prescribed) add(DosePrompt.DifferentAmount(prescribed, given))
        if (InputValidator.isLargeDose(given, prescribed)) add(DosePrompt.LargeAmount(given))
    }
}
