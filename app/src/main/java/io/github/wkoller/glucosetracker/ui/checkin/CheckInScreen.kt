package io.github.wkoller.glucosetracker.ui.checkin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wkoller.glucosetracker.R
import io.github.wkoller.glucosetracker.domain.dosing.DoseNotice
import io.github.wkoller.glucosetracker.domain.dosing.DosePrompt
import io.github.wkoller.glucosetracker.domain.format.Measures
import io.github.wkoller.glucosetracker.domain.validation.InputValidator
import io.github.wkoller.glucosetracker.domain.model.DoseStatus
import io.github.wkoller.glucosetracker.domain.model.MedicineKind
import io.github.wkoller.glucosetracker.domain.model.MeterFlag
import io.github.wkoller.glucosetracker.domain.model.SkipReason
import io.github.wkoller.glucosetracker.domain.model.Slot
import io.github.wkoller.glucosetracker.domain.schedule.NextStep
import io.github.wkoller.glucosetracker.domain.validation.NumberInput
import io.github.wkoller.glucosetracker.tts.LocalSpeaker
import io.github.wkoller.glucosetracker.ui.UiFormat
import io.github.wkoller.glucosetracker.ui.appContainer
import io.github.wkoller.glucosetracker.ui.appViewModel
import io.github.wkoller.glucosetracker.ui.components.BglValue
import io.github.wkoller.glucosetracker.ui.components.BigButton
import io.github.wkoller.glucosetracker.ui.components.ButtonStyle
import io.github.wkoller.glucosetracker.ui.components.ConfirmDialog
import io.github.wkoller.glucosetracker.ui.components.DialButton
import io.github.wkoller.glucosetracker.ui.components.EMERGENCY_NUMBER
import io.github.wkoller.glucosetracker.ui.components.FactRow
import io.github.wkoller.glucosetracker.ui.components.LabeledField
import io.github.wkoller.glucosetracker.ui.components.NoticeCard
import io.github.wkoller.glucosetracker.ui.components.NoticeKind
import io.github.wkoller.glucosetracker.ui.components.NumberEntryScaffold
import io.github.wkoller.glucosetracker.ui.components.OptionRow
import io.github.wkoller.glucosetracker.ui.components.ScaleTable
import io.github.wkoller.glucosetracker.ui.components.SectionCard
import io.github.wkoller.glucosetracker.ui.components.SpeakButton
import io.github.wkoller.glucosetracker.ui.components.StatusChip
import io.github.wkoller.glucosetracker.ui.components.StepScaffold
import io.github.wkoller.glucosetracker.ui.components.labelRes
import io.github.wkoller.glucosetracker.ui.components.meterKeys
import io.github.wkoller.glucosetracker.ui.components.meterShowsRes
import io.github.wkoller.glucosetracker.ui.components.wordRes
import io.github.wkoller.glucosetracker.ui.components.label
import io.github.wkoller.glucosetracker.ui.components.phrase
import io.github.wkoller.glucosetracker.ui.components.tomorrowPhrase
import io.github.wkoller.glucosetracker.ui.theme.LocalUiPrefs
import kotlinx.coroutines.delay
import java.time.Instant

@Composable
fun CheckInScreen(onClose: () -> Unit, onMeasure: (String) -> Unit, onCheckIn: (Slot) -> Unit) {
    val vm = appViewModel { container, handle -> CheckInViewModel(container, handle) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    BackHandler { if (!vm.back()) onClose() }

    if (ui.loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (ui.plan == null) {
        NoPlanStep(onClose)
        return
    }
    val onBack = { if (!vm.back()) onClose() }

    when (ui.step) {
        CheckInStep.BGL -> BglStep(ui, vm, onBack)
        CheckInStep.LOW -> LowStep(ui, vm, onBack)
        CheckInStep.RESULT -> ResultStep(ui, vm, onBack)
        CheckInStep.CORRECTION_AMOUNT, CheckInStep.MEDICINE_AMOUNT -> AmountStep(ui, vm, onBack)
        CheckInStep.SKIP_REASON -> SkipReasonStep(ui, vm, onBack)
        CheckInStep.MEDICINE -> MedicineStep(ui, vm, onBack)
        CheckInStep.TABLETS -> TabletsStep(ui, vm, onBack)
        CheckInStep.DONE -> DoneStep(ui, onClose, onMeasure, onCheckIn, onNote = vm::startNote)
        CheckInStep.NOTE -> NoteStep(ui, vm, onBack)
    }

    ui.confirm?.let { pending -> DoseConfirmDialog(ui, pending, vm) }
}

/** Shown in place of the check-in when no plan has been set up, so there is no scale to give a dose from. */
@Composable
private fun NoPlanStep(onClose: () -> Unit) {
    StepScaffold(
        step = 0,
        stepCount = 0,
        title = stringResource(R.string.home_check_bgl),
        onBack = onClose,
        actions = { BigButton(stringResource(R.string.go_home), onClick = onClose, icon = R.drawable.ic_home) },
    ) {
        Text(stringResource(R.string.checkin_no_plan), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun BglStep(ui: CheckInUi, vm: CheckInViewModel, onBack: () -> Unit) {
    var choosingSlot by remember { mutableStateOf(false) }
    // A short error sits beside the keypad. When the meter may be showing LO or HI, the full explanation goes above.
    val error = when (ui.bglError) {
        NumberInput.Empty -> R.string.checkin_bgl_empty
        NumberInput.NotANumber -> R.string.checkin_bgl_not_number_short
        NumberInput.TooLow -> R.string.checkin_bgl_too_low_short
        NumberInput.TooHigh -> R.string.checkin_bgl_too_high_short
        else -> null
    }
    val explanation = when (ui.bglError) {
        NumberInput.TooLow -> R.string.checkin_bgl_too_low
        NumberInput.TooHigh -> R.string.checkin_bgl_too_high
        else -> null
    }
    // Everything to press sits beside the keypad or beside Back, so nothing is hidden under the keypad on a small screen.
    val flag = ui.bglFlag
    NumberEntryScaffold(
        title = stringResource(R.string.checkin_bgl_title, ui.slot.phrase()),
        onBack = onBack,
        value = ui.bglText,
        display = flag?.let { stringResource(it.wordRes()) } ?: ui.bglText,
        displayDescription = flag?.let { stringResource(it.meterShowsRes()) },
        unit = if (flag == null) stringResource(R.string.unit_mmol) else "",
        onValueChange = vm::setBglText,
        error = error?.let { stringResource(it) },
        maxDecimals = 1,
        maxIntegerDigits = 2,
        wordKeys = meterKeys(flag, vm::meterShows),
        headerAction = { TimeOfDayButton(ui.slot, onChoose = { choosingSlot = true }) },
        action = { BigButton(stringResource(R.string.next), onClick = vm::submitBgl, enabled = !ui.busy) },
    ) {
        explanation?.let { NoticeCard(NoticeKind.DANGER, stringResource(R.string.checkin_check_number), stringResource(it)) }
        Text(stringResource(R.string.checkin_bgl_body), style = MaterialTheme.typography.bodyLarge)
    }
    if (choosingSlot) {
        AlertDialog(
            onDismissRequest = { choosingSlot = false },
            title = { Text(stringResource(R.string.checkin_which_time), style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Slot.entries.forEach { slot ->
                        OptionRow(slot.label(), null, ui.slot == slot, { vm.setSlot(slot); choosingSlot = false })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { choosingSlot = false }) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.labelLarge) }
            },
        )
    }
}

/**
 * The check this reading belongs to, such as Breakfast, in a button that opens the list of checks. It
 * shows the current choice like a form field, with an arrow to say it can be changed. At the very largest
 * text sizes the "Time of day" label is left out, so the button stays one line and fits above the keypad.
 */
@Composable
private fun TimeOfDayButton(slot: Slot, onChoose: () -> Unit) {
    val prefs = LocalUiPrefs.current
    val showLabel = LocalDensity.current.fontScale <= TIME_LABEL_MAX_FONT_SCALE
    val name = slot.label()
    val description = stringResource(R.string.checkin_time_of_day_now, slot.phrase())
    val actionLabel = stringResource(R.string.checkin_change_time_of_day)
    OutlinedButton(
        onClick = onChoose,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
        contentPadding = PaddingValues(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        modifier = Modifier
            .heightIn(min = 56.dp)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                testTag = "time_of_day"
                onClick(label = actionLabel) {
                    onChoose()
                    true
                }
            },
    ) {
        if (prefs.showIcons) {
            Icon(painterResource(R.drawable.ic_schedule), contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
        }
        Column {
            if (showLabel) {
                Text(stringResource(R.string.checkin_time_of_day), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(name, style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.width(6.dp))
        Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun LowStep(ui: CheckInUi, vm: CheckInViewModel, onBack: () -> Unit) {
    val plan = ui.plan ?: return
    val reading = ui.reading ?: return
    val readingText = if (reading.meterFlag == MeterFlag.LO) stringResource(R.string.checkin_reading_lo) else stringResource(R.string.bgl_amount, Measures.formatTenths(reading.tenths))
    val message = stringResource(R.string.checkin_low_body, readingText, plan.correctionInsulin, Measures.formatTenths(plan.targets.hypoTenths))
    AutoSpeak(message)
    StepScaffold(
        step = 2,
        stepCount = 0,
        title = stringResource(R.string.checkin_low_title),
        onBack = onBack,
        actions = {
            if (ui.recheckAt == null) {
                BigButton(stringResource(R.string.checkin_low_start_timer), onClick = vm::startRecheckTimer, icon = R.drawable.ic_timer)
            } else {
                BigButton(stringResource(R.string.checkin_low_new_reading), onClick = vm::enterNewReading, icon = R.drawable.ic_water_drop)
            }
        },
        moreActions = {
            if (ui.recheckAt == null) {
                BigButton(stringResource(R.string.checkin_low_new_reading), onClick = vm::enterNewReading, icon = R.drawable.ic_water_drop, style = ButtonStyle.SECONDARY)
            }
            BigButton(stringResource(R.string.checkin_low_continue), onClick = vm::continueAfterLow, style = ButtonStyle.SECONDARY)
        },
    ) {
        StatusChip(ui.advice!!.status)
        NoticeCard(NoticeKind.DANGER, stringResource(R.string.checkin_low_notice_title), message)
        ui.recheckAt?.let { RecheckCountdown(it) }
        NoticeCard(NoticeKind.WARNING, stringResource(R.string.checkin_low_help_title), stringResource(R.string.checkin_low_help)) {
            CallButtons()
        }
        SectionCard(stringResource(R.string.low_treatment_title)) {
            if (LocalUiPrefs.current.showHelperText) Text(stringResource(R.string.low_treatment_body), style = MaterialTheme.typography.bodyLarge)
            LowTreatment.entries.forEach { treatment ->
                OptionRow(stringResource(treatment.labelRes), null, ui.treatments[reading.id] == treatment, { vm.chooseTreatment(treatment) })
            }
        }
        SpeakButton(message)
    }
}

/** Buttons that open the phone's dialler with 000, and with the support person's number when one is saved. */
@Composable
private fun CallButtons() {
    val settings by appContainer().settingsStore.settings.collectAsStateWithLifecycle(null)
    DialButton(stringResource(R.string.low_call_emergency), EMERGENCY_NUMBER, style = ButtonStyle.DANGER)
    settings?.takeIf { it.hasSupportPerson }?.let { person ->
        val label = if (person.supportName.isBlank()) stringResource(R.string.low_call_support_unnamed) else stringResource(R.string.low_call_support, person.supportName)
        DialButton(label, person.supportPhone)
    }
}

@Composable
private fun RecheckCountdown(at: Instant) {
    val context = LocalContext.current
    fun secondsLeft() = ((at.toEpochMilli() - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
    var remaining by remember(at) { mutableLongStateOf(secondsLeft()) }
    LaunchedEffect(at) {
        while (true) {
            remaining = secondsLeft()
            if (remaining == 0L) break
            delay(1000)
        }
    }
    val time = UiFormat.time(context, at)
    val text = if (remaining > 0) stringResource(R.string.checkin_low_timer_running, time, remaining / 60, remaining % 60) else stringResource(R.string.checkin_low_timer_done)
    // The seconds change every second, which a screen reader would keep reading out, so it hears the whole minutes instead.
    val minutesLeft = ((remaining + 59) / 60).toInt()
    val spoken = if (remaining > 0) pluralStringResource(R.plurals.checkin_low_timer_spoken, minutesLeft, time, minutesLeft) else text
    SectionCard(stringResource(R.string.checkin_low_timer_title), icon = R.drawable.ic_timer) {
        Text(
            text,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.clearAndSetSemantics {
                contentDescription = spoken
                liveRegion = LiveRegionMode.Polite
            },
        )
    }
}

@Composable
private fun ResultStep(ui: CheckInUi, vm: CheckInViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val plan = ui.plan ?: return
    val advice = ui.advice ?: return
    val insulin = plan.correctionInsulin
    val readingText = if (advice.meterFlag == MeterFlag.HI) stringResource(R.string.checkin_reading_hi) else stringResource(R.string.bgl_amount, Measures.formatTenths(advice.tenths))
    val unitsText = UiFormat.units(context, advice.units.toDouble())
    val headline = stringResource(R.string.checkin_result_reading, readingText)
    val doseSentence = if (advice.units > 0) {
        stringResource(R.string.checkin_result_dose, unitsText, insulin)
    } else {
        stringResource(R.string.checkin_result_no_dose, insulin)
    }
    val noticeTexts = advice.notices.mapNotNull { notice -> noticeText(notice, ui, unitsText) }
    // A level that is back up after a low earlier in this check-in can drop again without some longer-acting carbohydrate.
    val recovered = if (ui.lowThisCheck) stringResource(R.string.checkin_low_recovered) else null
    val spoken = (listOf(headline, doseSentence) + noticeTexts.map { it.second } + listOfNotNull(recovered)).joinToString(" ")
    AutoSpeak(spoken)

    StepScaffold(
        step = 2,
        stepCount = 0,
        title = stringResource(R.string.checkin_result_title, ui.slot.phrase()),
        onBack = onBack,
        actions = {
            if (advice.units > 0) {
                BigButton(stringResource(R.string.checkin_gave_amount, unitsText), onClick = vm::giveSuggested, icon = R.drawable.ic_check, enabled = !ui.busy)
            } else {
                BigButton(stringResource(R.string.continue_label), onClick = vm::continueWithoutDose, enabled = !ui.busy)
            }
        },
        moreActions = if (advice.units > 0) {
            {
                BigButton(stringResource(R.string.checkin_gave_other), onClick = vm::enterOtherAmount, style = ButtonStyle.SECONDARY)
                BigButton(stringResource(R.string.checkin_not_given), onClick = vm::notGivenCorrection, style = ButtonStyle.SECONDARY)
            }
        } else {
            null
        },
    ) {
        Text(headline, style = MaterialTheme.typography.titleLarge)
        if (advice.meterFlag == null) BglValue(advice.tenths)
        StatusChip(advice.status)
        SectionCard(title = null) {
            Text(doseSentence, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (advice.units > 0) Text(unitsText, style = MaterialTheme.typography.displayLarge)
        }
        noticeTexts.forEach { (kind, text, title) -> NoticeCard(kind, title, text) }
        recovered?.let { NoticeCard(NoticeKind.INFO, stringResource(R.string.checkin_low_recovered_title), it) }
        SpeakButton(spoken)
        ScaleTable(plan.scale, insulin, advice.bandIndex)
    }
}

private data class NoticeText(val kind: NoticeKind, val second: String, val title: String)

@Composable
private fun noticeText(notice: DoseNotice, ui: CheckInUi, unitsText: String): NoticeText? {
    val context = LocalContext.current
    val plan = ui.plan ?: return null
    val insulin = plan.correctionInsulin
    return when (notice) {
        DoseNotice.Hypo -> null
        DoseNotice.NotPrescribedTime -> {
            val listed = plan.slots.filter { it.correctionPrescribed }.map { it.slot.phrase() }
            val body = if (listed.isEmpty()) {
                stringResource(R.string.checkin_notice_not_prescribed_none, insulin, unitsText, ui.slot.phrase())
            } else {
                stringResource(R.string.checkin_notice_not_prescribed, insulin, UiFormat.joinWithAnd(context, listed), unitsText, ui.slot.phrase())
            }
            NoticeText(NoticeKind.WARNING, body, stringResource(R.string.checkin_notice_not_prescribed_title))
        }
        DoseNotice.TopOfScale -> NoticeText(NoticeKind.WARNING, stringResource(R.string.checkin_notice_top), stringResource(R.string.checkin_notice_top_title))
        DoseNotice.MeterHigh -> NoticeText(NoticeKind.DANGER, stringResource(R.string.checkin_notice_meter_hi), stringResource(R.string.checkin_notice_meter_hi_title))
        is DoseNotice.AlreadyDosed -> NoticeText(
            NoticeKind.DANGER,
            stringResource(R.string.checkin_notice_already, UiFormat.units(context, notice.amount), insulin, UiFormat.time(context, notice.at)),
            stringResource(R.string.checkin_notice_already_title),
        )
    }
}

@Composable
private fun AmountStep(ui: CheckInUi, vm: CheckInViewModel, onBack: () -> Unit) {
    val plan = ui.plan ?: return
    val name = if (ui.step == CheckInStep.MEDICINE_AMOUNT) ui.currentInsulin?.medicine?.displayName.orEmpty() else plan.correctionInsulin
    val error = ui.amountError?.let { stringResource(R.string.checkin_amount_invalid) }
    NumberEntryScaffold(
        title = stringResource(R.string.checkin_amount_title, name),
        onBack = onBack,
        value = ui.amountText,
        unit = stringResource(R.string.units_word),
        onValueChange = vm::setAmountText,
        error = error,
        maxDecimals = 1,
        maxIntegerDigits = InputValidator.DOSE_INTEGER_DIGITS,
        action = { BigButton(stringResource(R.string.next), onClick = vm::submitAmount, enabled = !ui.busy) },
    )
}

@Composable
private fun SkipReasonStep(ui: CheckInUi, vm: CheckInViewModel, onBack: () -> Unit) {
    val name = when (val target = ui.skipTarget) {
        is DoseTarget.Fixed -> target.due.medicine.displayName
        else -> ui.plan?.correctionInsulin.orEmpty()
    }
    StepScaffold(
        step = 3,
        stepCount = 0,
        title = stringResource(R.string.checkin_reason_title, name),
        onBack = onBack,
        actions = {},
    ) {
        listOf(SkipReason.NOT_EATING, SkipReason.DOCTOR_ADVICE, SkipReason.OTHER).forEach { reason ->
            BigButton(stringResource(reason.labelRes()), onClick = { vm.chooseReason(reason) }, style = ButtonStyle.SECONDARY, enabled = !ui.busy)
        }
    }
}

@Composable
private fun MedicineStep(ui: CheckInUi, vm: CheckInViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val due = ui.currentInsulin ?: return
    val amountText = UiFormat.dose(context, due.amount, due.medicine.kind, due.medicine.unit)
    val sentence = stringResource(R.string.checkin_medicine_due, due.medicine.displayName, amountText, ui.slot.phrase())
    StepScaffold(
        step = 4,
        stepCount = 0,
        title = due.medicine.displayName,
        onBack = onBack,
        actions = {
            BigButton(stringResource(R.string.checkin_gave_amount, amountText), onClick = vm::giveMedicine, icon = R.drawable.ic_check, enabled = !ui.busy)
        },
        moreActions = {
            BigButton(stringResource(R.string.checkin_gave_other), onClick = vm::enterOtherAmount, style = ButtonStyle.SECONDARY)
            BigButton(stringResource(R.string.checkin_not_given), onClick = vm::notGivenMedicine, style = ButtonStyle.SECONDARY)
        },
    ) {
        Text(sentence, style = MaterialTheme.typography.titleLarge)
        Text(amountText, style = MaterialTheme.typography.displayLarge)
        if (ui.lowThisCheck) {
            NoticeCard(NoticeKind.WARNING, stringResource(R.string.checkin_medicine_after_low_title), stringResource(R.string.checkin_medicine_after_low, due.medicine.displayName))
        }
        SpeakButton(sentence)
    }
}

@Composable
private fun TabletsStep(ui: CheckInUi, vm: CheckInViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    StepScaffold(
        step = 5,
        stepCount = 0,
        title = stringResource(R.string.checkin_tablets_title, ui.slot.phrase()),
        onBack = onBack,
        actions = {
            if (ui.tabletsSeparately) {
                val allAnswered = ui.dueOthers.all { it.medicine.key in ui.tabletAnswers }
                BigButton(stringResource(R.string.save), onClick = vm::saveTablets, enabled = allAnswered && !ui.busy)
            } else {
                BigButton(stringResource(R.string.checkin_tablets_all), onClick = vm::tookAllOthers, icon = R.drawable.ic_check, enabled = !ui.busy)
            }
        },
        moreActions = if (ui.tabletsSeparately) {
            null
        } else {
            { BigButton(stringResource(R.string.checkin_tablets_some), onClick = vm::answerSeparately, style = ButtonStyle.SECONDARY) }
        },
    ) {
        ui.dueOthers.forEach { due ->
            SectionCard(due.medicine.displayName, icon = R.drawable.ic_medication) {
                Text(UiFormat.dose(context, due.amount, due.medicine.kind, due.medicine.unit), style = MaterialTheme.typography.titleLarge)
                if (ui.tabletsSeparately) {
                    val answer = ui.tabletAnswers[due.medicine.key]
                    OptionRow(stringResource(R.string.checkin_tablet_taken), null, answer == true, { vm.setTablet(due.medicine.key, true) })
                    OptionRow(stringResource(R.string.checkin_tablet_not_taken), null, answer == false, { vm.setTablet(due.medicine.key, false) })
                }
            }
        }
    }
}

@Composable
private fun DoneStep(ui: CheckInUi, onClose: () -> Unit, onMeasure: (String) -> Unit, onCheckIn: (Slot) -> Unit, onNote: () -> Unit) {
    val context = LocalContext.current
    val next = ui.nextStep
    val hasNextButton = next == NextStep.Weigh || next == NextStep.MeasureWaist || (next is NextStep.CheckIn && next.slot != ui.slot)
    StepScaffold(
        step = 6,
        stepCount = 0,
        title = stringResource(R.string.checkin_done_title),
        onBack = null,
        actions = {
            when {
                next == NextStep.Weigh -> BigButton(stringResource(R.string.home_record_weight), onClick = { onMeasure("weight") }, icon = R.drawable.ic_monitor_weight)
                next == NextStep.MeasureWaist -> BigButton(stringResource(R.string.home_record_waist), onClick = { onMeasure("waist") }, icon = R.drawable.ic_straighten)
                next is NextStep.CheckIn && next.slot != ui.slot ->
                    BigButton(stringResource(R.string.checkin_done_next_check, next.slot.phrase()), onClick = { onCheckIn(next.slot) }, icon = R.drawable.ic_water_drop)
                else -> BigButton(stringResource(R.string.go_home), onClick = onClose, icon = R.drawable.ic_home)
            }
        },
        moreActions = if (hasNextButton) {
            { BigButton(stringResource(R.string.go_home), onClick = onClose, icon = R.drawable.ic_home, style = ButtonStyle.SECONDARY) }
        } else {
            null
        },
    ) {
        Text(stringResource(R.string.checkin_done_body, ui.slot.phrase()), style = MaterialTheme.typography.bodyLarge)
        SectionCard(stringResource(R.string.checkin_done_summary)) {
            ui.readings.forEach { reading ->
                val value = when (reading.meterFlag) {
                    MeterFlag.LO -> stringResource(R.string.checkin_reading_lo)
                    MeterFlag.HI -> stringResource(R.string.checkin_reading_hi)
                    null -> stringResource(R.string.bgl_amount, Measures.formatTenths(reading.tenths))
                }
                FactRow(stringResource(R.string.bgl_short_label), value)
            }
            ui.recorded.forEach { dose ->
                val kind = dose.medicineKind
                val value = when (dose.status) {
                    DoseStatus.GIVEN -> stringResource(R.string.dose_given, UiFormat.dose(context, dose.givenAmount ?: 0.0, kind, dose.unit))
                    DoseStatus.SKIPPED -> stringResource(R.string.dose_not_given)
                    DoseStatus.NOT_NEEDED -> stringResource(R.string.dose_not_needed)
                }
                FactRow(dose.medicineName, value)
            }
            if (ui.note.isNotBlank()) FactRow(stringResource(R.string.edit_note), ui.note)
        }
        if (ui.readings.isNotEmpty() || ui.recorded.isNotEmpty()) {
            BigButton(
                stringResource(if (ui.note.isBlank()) R.string.editor_add_note else R.string.checkin_change_note),
                onClick = onNote,
                icon = R.drawable.ic_edit,
                style = ButtonStyle.SECONDARY,
            )
        }
        when (next) {
            is NextStep.AllDone -> {
                val nextSlot = next.nextSlot
                val nextTime = next.nextTime
                if (nextSlot != null && nextTime != null) Text(
                    stringResource(
                        R.string.home_next_later,
                        if (next.isTomorrow) nextSlot.tomorrowPhrase() else nextSlot.phrase(),
                        UiFormat.time(context, nextTime),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            NextStep.Weigh -> Text(stringResource(R.string.home_next_weigh), style = MaterialTheme.typography.titleMedium)
            NextStep.MeasureWaist -> Text(stringResource(R.string.home_next_waist), style = MaterialTheme.typography.titleMedium)
            else -> Unit
        }
    }
}

/** An optional note at the end of a check-in, such as "Did not feel like eating lunch". */
@Composable
private fun NoteStep(ui: CheckInUi, vm: CheckInViewModel, onBack: () -> Unit) {
    StepScaffold(
        step = 7,
        stepCount = 0,
        title = stringResource(R.string.editor_note_title),
        onBack = onBack,
        actions = { BigButton(stringResource(R.string.save), onClick = vm::saveNote, icon = R.drawable.ic_check, enabled = !ui.busy) },
    ) {
        Text(stringResource(R.string.editor_note_body), style = MaterialTheme.typography.bodyLarge)
        LabeledField(stringResource(R.string.edit_note), ui.noteText, vm::setNoteText, hint = stringResource(R.string.edit_note_hint), singleLine = false)
    }
}

@Composable
private fun DoseConfirmDialog(ui: CheckInUi, pending: PendingConfirm, vm: CheckInViewModel) {
    val context = LocalContext.current
    val plan = ui.plan ?: return
    val name = when (val target = pending.target) {
        is DoseTarget.Fixed -> target.due.medicine.displayName
        DoseTarget.Correction -> plan.correctionInsulin
    }
    val kind = (pending.target as? DoseTarget.Fixed)?.due?.medicine?.kind ?: MedicineKind.INSULIN
    val unit = (pending.target as? DoseTarget.Fixed)?.due?.medicine?.unit ?: CheckInViewModel.UNITS
    val amount = UiFormat.dose(context, pending.amount, kind, unit)
    val messages = pending.prompts.map { prompt ->
        when (prompt) {
            is DosePrompt.AlreadyDosed -> stringResource(R.string.confirm_already, UiFormat.units(context, prompt.amount), name, UiFormat.time(context, prompt.at))
            is DosePrompt.NotPrescribedTime -> stringResource(R.string.confirm_not_prescribed, name, prompt.slot.phrase())
            is DosePrompt.DifferentAmount -> {
                val prescribed = UiFormat.dose(context, prompt.prescribed, kind, unit)
                if (pending.target == DoseTarget.Correction && ui.advice != null) {
                    stringResource(R.string.confirm_different_correction, prescribed, Measures.formatTenths(ui.advice.tenths), amount)
                } else {
                    stringResource(R.string.confirm_different_fixed, prescribed, name, amount)
                }
            }
            is DosePrompt.LargeAmount -> stringResource(R.string.confirm_large)
        }
    }
    ConfirmDialog(
        title = stringResource(R.string.confirm_title),
        messages = messages + stringResource(R.string.confirm_question, amount, name),
        confirmText = stringResource(R.string.confirm_record, amount),
        dismissText = stringResource(R.string.go_back),
        onConfirm = vm::confirmDose,
        onDismiss = vm::cancelConfirm,
    )
}

/** Reads a result aloud once when it first appears, if the user has turned that on. */
@Composable
private fun AutoSpeak(text: String) {
    val prefs = LocalUiPrefs.current
    val speaker = LocalSpeaker.current
    LaunchedEffect(text) { if (prefs.readAloud) speaker?.speak(text, prefs.speechRate) }
}

/** Above this text scale the time-of-day button shows only the check's name. */
private const val TIME_LABEL_MAX_FONT_SCALE = 1.5f
