package com.parlor.games.whodunit.ui.screens.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.parlor.content.repository.CaseRepository
import com.parlor.content.schema.CaseSummary
import com.parlor.core.result.DataError
import com.parlor.core.result.Result
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.backdrop.TablePrint
import com.parlor.designsystem.components.CandleFlame
import com.parlor.designsystem.components.EmptyState
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ScreenHeader
import com.parlor.designsystem.components.SectionDivider
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.whodunit.WhodunitIds
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.case_picker_back_description
import com.parlor.games.whodunit.resources.case_picker_continue
import com.parlor.games.whodunit.resources.case_picker_continue_description_format
import com.parlor.games.whodunit.resources.case_picker_empty
import com.parlor.games.whodunit.resources.case_picker_eyebrow
import com.parlor.games.whodunit.resources.case_picker_filter_all
import com.parlor.games.whodunit.resources.case_picker_filter_arabic
import com.parlor.games.whodunit.resources.case_picker_filter_empty
import com.parlor.games.whodunit.resources.case_picker_filter_english
import com.parlor.games.whodunit.resources.case_picker_language_arabic
import com.parlor.games.whodunit.resources.case_picker_language_english
import com.parlor.games.whodunit.resources.case_picker_language_format
import com.parlor.games.whodunit.resources.case_picker_mode_classic
import com.parlor.games.whodunit.resources.case_picker_mode_elimination
import com.parlor.games.whodunit.resources.case_picker_mode_unknown
import com.parlor.games.whodunit.resources.case_picker_modes_format
import com.parlor.games.whodunit.resources.case_picker_offline
import com.parlor.games.whodunit.resources.case_picker_player_range_format
import com.parlor.games.whodunit.resources.case_picker_players_format
import com.parlor.games.whodunit.resources.case_picker_subtitle
import com.parlor.games.whodunit.resources.case_picker_title
import com.parlor.games.whodunit.resources.data_error_corrupted
import com.parlor.games.whodunit.resources.data_error_disk_full
import com.parlor.games.whodunit.resources.data_error_io
import com.parlor.games.whodunit.resources.data_error_not_found
import com.parlor.games.whodunit.resources.data_error_permission_denied
import com.parlor.games.whodunit.resources.data_error_unknown
import com.parlor.games.whodunit.resources.library_load_error_format
import com.parlor.games.whodunit.resources.whodunit_list_separator
import com.parlor.sdk.host.CaseCatalogPort
import com.parlor.sdk.host.asCaseCatalogPort
import org.jetbrains.compose.resources.stringResource

/** Bilingual, offline story shelf used by local and host setup. */
@Composable
fun WhodunitCasePickerScreen(
    repository: CaseRepository,
    onCasePicked: (CaseSummary) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    availableCaseIds: Set<String>? = null,
    packControls: (@Composable () -> Unit)? = null,
) {
    val caseCatalog = remember(repository) { repository.asCaseCatalogPort() }
    WhodunitCasePickerScreen(
        caseCatalog = caseCatalog,
        onCasePicked = onCasePicked,
        onBack = onBack,
        modifier = modifier,
        availableCaseIds = availableCaseIds,
        packControls = packControls,
    )
}

/** Bilingual, offline story shelf backed by the SDK [CaseCatalogPort]. */
@Composable
fun WhodunitCasePickerScreen(
    caseCatalog: CaseCatalogPort,
    onCasePicked: (CaseSummary) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    availableCaseIds: Set<String>? = null,
    packControls: (@Composable () -> Unit)? = null,
    initialSelectedCaseId: String? = null,
) {
    val casesResult by produceState<Result<List<CaseSummary>, DataError>?>(
        initialValue = null,
        key1 = caseCatalog,
    ) {
        value = caseCatalog.listCases(WhodunitIds.GameId)
    }
    var filter by remember { mutableStateOf(CaseFilter.All) }
    var selectedCaseId by remember(initialSelectedCaseId) { mutableStateOf(initialSelectedCaseId) }

    val header: @Composable () -> Unit = {
        ScreenHeader(
            title = stringResource(Res.string.case_picker_title),
            eyebrow = stringResource(Res.string.case_picker_eyebrow),
            subtitle = stringResource(Res.string.case_picker_subtitle),
            onBack = onBack,
            compact = true,
            backContentDescription = stringResource(Res.string.case_picker_back_description),
        )
    }

    HeroBackdrop(modifier = modifier.fillMaxSize(), print = TablePrint.Ledger) {
        when (val state = casesResult) {
            null -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .parlorSafeContentPadding(ParlorTheme.spacing.m),
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
            ) {
                header()
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    CandleFlame(size = ParlorTheme.iconSize.xl)
                }
            }
            is Result.Failure -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .parlorSafeContentPadding(ParlorTheme.spacing.m),
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
            ) {
                header()
                EmptyState(
                    title = stringResource(
                        Res.string.library_load_error_format,
                        dataErrorMessage(state.error),
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
            is Result.Success -> {
                val filteredCases = remember(state.data, availableCaseIds) {
                    state.data.filter { availableCaseIds == null || it.caseId in availableCaseIds }
                }
                CaseLibrary(
                    cases = filteredCases,
                    header = header,
                    packControls = packControls,
                    filter = filter,
                    selectedCaseId = selectedCaseId,
                    onFilterSelected = { filter = it },
                    onCaseSelected = { selectedCaseId = it.caseId },
                    onContinue = onCasePicked,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun CaseLibrary(
    cases: List<CaseSummary>,
    filter: CaseFilter,
    selectedCaseId: String?,
    onFilterSelected: (CaseFilter) -> Unit,
    onCaseSelected: (CaseSummary) -> Unit,
    onContinue: (CaseSummary) -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
    packControls: (@Composable () -> Unit)? = null,
) {
    if (cases.isEmpty()) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .parlorSafeContentPadding(ParlorTheme.spacing.m),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
        ) {
            header()
            EmptyState(
                title = stringResource(Res.string.case_picker_empty),
                modifier = Modifier.weight(1f),
            )
        }
        return
    }

    val visibleCases = remember(cases, filter) { cases.filter(filter::accepts) }
    val selected = visibleCases.firstOrNull { it.caseId == selectedCaseId }
        ?: visibleCases.firstOrNull()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .parlorSafeContentPadding(
                horizontal = ParlorTheme.spacing.m,
                top = ParlorTheme.spacing.m,
                bottom = ParlorTheme.spacing.l,
            ),
        verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
    ) {
        header()
        FilterRow(filter = filter, onSelected = onFilterSelected)
        packControls?.invoke()
        if (visibleCases.isEmpty()) {
            EmptyState(
                title = stringResource(Res.string.case_picker_filter_empty),
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
            ) {
                visibleCases.forEach { summary ->
                    CaseRow(
                        summary = summary,
                        selected = summary.caseId == selected?.caseId,
                        onClick = { onCaseSelected(summary) },
                    )
                }
            }
            selected?.let { current -> ContinueCaseButton(current, onContinue) }
        }
    }
}

@Composable
private fun ContinueCaseButton(current: CaseSummary, onContinue: (CaseSummary) -> Unit) {
    ParlorButton(
        label = stringResource(Res.string.case_picker_continue),
        contentDescription = stringResource(
            Res.string.case_picker_continue_description_format,
            current.title,
        ),
        onClick = { onContinue(current) },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun FilterRow(filter: CaseFilter, onSelected: (CaseFilter) -> Unit) {
    val compactTypography = LocalDensity.current.fontScale >= COMPACT_FONT_SCALE_LIMIT
    val colors = ParlorTheme.colors
    val pillRadius = ParlorTheme.radii.pill
    val pillShape = remember(pillRadius) { RoundedCornerShape(pillRadius) }
    val containerModifier = if (compactTypography) {
        Modifier.fillMaxWidth().selectableGroup()
    } else {
        Modifier
            .fillMaxWidth()
            .clip(pillShape)
            .background(colors.surfaceElevated)
            .border(ParlorTheme.borders.hairline, colors.borderSubtle, pillShape)
            .padding(ParlorTheme.spacing.xs)
            .selectableGroup()
    }
    FlowRow(
        modifier = containerModifier,
        horizontalArrangement = if (compactTypography) {
            Arrangement.spacedBy(ParlorTheme.spacing.s)
        } else {
            Arrangement.spacedBy(ParlorTheme.spacing.xxs, Alignment.CenterHorizontally)
        },
        verticalArrangement = Arrangement.spacedBy(
            if (compactTypography) ParlorTheme.spacing.s else ParlorTheme.spacing.xxs,
        ),
    ) {
        CaseFilter.entries.forEach { option ->
            val label = when (option) {
                CaseFilter.All -> stringResource(Res.string.case_picker_filter_all)
                CaseFilter.English -> stringResource(Res.string.case_picker_filter_english)
                CaseFilter.Arabic -> stringResource(Res.string.case_picker_filter_arabic)
            }
            val selected = option == filter
            val chipWidth = if (compactTypography) Modifier.widthIn(min = 48.dp) else Modifier.weight(1f)
            val tabBackground = when {
                selected -> colors.accentEmber
                compactTypography -> colors.surfaceElevated
                else -> colors.transparent
            }
            val tabBorder = when {
                selected -> colors.transparent
                compactTypography -> colors.borderSubtle
                else -> colors.transparent
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = chipWidth
                    .heightIn(min = 48.dp)
                    .clip(pillShape)
                    .background(tabBackground)
                    .border(ParlorTheme.borders.hairline, tabBorder, pillShape)
                    .selectable(
                        selected = selected,
                        role = Role.RadioButton,
                        onClick = { onSelected(option) },
                    )
                    .padding(
                        horizontal = if (compactTypography) ParlorTheme.spacing.m else ParlorTheme.spacing.xs,
                        vertical = ParlorTheme.spacing.s,
                    ),
            ) {
                Text(
                    text = label,
                    style = ParlorTheme.typography.labelMedium,
                    color = if (selected) colors.textOnAccent else colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun CaseRow(
    summary: CaseSummary,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val languageName = when (caseLanguageLabel(summary.language)) {
        CaseLanguageLabel.English -> stringResource(Res.string.case_picker_language_english)
        CaseLanguageLabel.Arabic -> stringResource(Res.string.case_picker_language_arabic)
        CaseLanguageLabel.Other -> summary.language
    }
    val languageLabel = stringResource(Res.string.case_picker_language_format, languageName)
    val playersLabel = stringResource(Res.string.case_picker_players_format, casePlayerRange(summary))
    val modeNames = localizedModeNames(summary.supportedModes)
    val modesLabel = stringResource(Res.string.case_picker_modes_format, modeNames)
    val offlineLabel = stringResource(Res.string.case_picker_offline)
    val listSeparator = stringResource(Res.string.whodunit_list_separator)
    val cardDescription = listOfNotNull(
        languageLabel,
        summary.title,
        summary.subtitle,
        playersLabel,
        modesLabel,
        offlineLabel,
    ).joinToString(listSeparator)
    val colors = ParlorTheme.colors
    val cardRadius = ParlorTheme.radii.card
    val cardShape = remember(cardRadius) { RoundedCornerShape(cardRadius) }
    ParlorCard(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (selected) 1.5.dp else ParlorTheme.borders.hairline,
                color = if (selected) colors.accentEmber else colors.borderSubtle,
                shape = cardShape,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = cardDescription
            }
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        cornerRadius = cardRadius,
        contentPadding = 16.dp,
        bordered = false,
        hero = selected,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val caseDirection = caseTextDirection(summary.language)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = summary.title,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    style = ParlorTheme.typography.headingMedium.copy(textDirection = caseDirection),
                    color = colors.textPrimary,
                )
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (selected) colors.accentEmber else colors.surfaceInset)
                        .border(
                            width = if (selected) 1.dp else 1.5.dp,
                            color = if (selected) colors.accentEmber else colors.borderElevated,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(ParlorIcons.Check, null, Modifier.size(13.dp), tint = colors.textOnAccent)
                    }
                }
            }
            summary.subtitle?.let { subtitle ->
                Text(
                    text = subtitle,
                    style = ParlorTheme.typography.bodyMedium.copy(textDirection = caseDirection),
                    color = colors.textSecondary,
                )
            }
            SectionDivider()
            val compactTypography = LocalDensity.current.fontScale >= COMPACT_FONT_SCALE_LIMIT
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (compactTypography) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = playersLabel,
                            style = ParlorTheme.typography.labelMedium,
                            color = if (selected) colors.accentEmber else colors.textPrimary,
                        )
                        Text(
                            text = modeNames,
                            style = ParlorTheme.typography.labelMedium,
                            color = colors.textSecondary,
                        )
                    }
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = playersLabel,
                            style = ParlorTheme.typography.labelMedium,
                            color = if (selected) colors.accentEmber else colors.textPrimary,
                        )
                        Text(
                            text = listSeparator.trim(),
                            style = ParlorTheme.typography.labelMedium,
                            color = colors.textTertiary,
                        )
                        Text(
                            text = modeNames,
                            style = ParlorTheme.typography.labelMedium,
                            color = colors.textSecondary,
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = languageName,
                        modifier = Modifier
                            .clip(CASE_TAG_SHAPE)
                            .background(if (selected) colors.accentEmber.copy(alpha = 0.14f) else colors.surfaceHigher)
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        style = ParlorTheme.typography.labelSmall,
                        color = if (selected) colors.accentEmber else colors.textSecondary,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.semanticSuccess),
                        )
                        Text(
                            text = offlineLabel,
                            style = ParlorTheme.typography.labelSmall,
                            color = colors.semanticSuccess,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun casePlayerRange(summary: CaseSummary): String =
    if (summary.supportedPlayerCounts.min == summary.supportedPlayerCounts.max) {
        summary.supportedPlayerCounts.min.toString()
    } else {
        stringResource(
            Res.string.case_picker_player_range_format,
            summary.supportedPlayerCounts.min,
            summary.supportedPlayerCounts.max,
        )
    }

internal enum class CaseLanguageLabel { English, Arabic, Other }

internal fun caseLanguageLabel(languageTag: String): CaseLanguageLabel =
    when (languageTag.substringBefore('-').lowercase()) {
        "en" -> CaseLanguageLabel.English
        "ar" -> CaseLanguageLabel.Arabic
        else -> CaseLanguageLabel.Other
    }

internal fun caseTextDirection(languageTag: String): TextDirection =
    when (caseLanguageLabel(languageTag)) {
        CaseLanguageLabel.Arabic -> TextDirection.Rtl
        CaseLanguageLabel.English -> TextDirection.Ltr
        CaseLanguageLabel.Other -> TextDirection.Content
    }

private enum class CaseFilter {
    All,
    English,
    Arabic,
    ;

    fun accepts(summary: CaseSummary): Boolean = when (this) {
        All -> true
        English -> caseLanguageLabel(summary.language) == CaseLanguageLabel.English
        Arabic -> caseLanguageLabel(summary.language) == CaseLanguageLabel.Arabic
    }
}

@Composable
private fun localizedModeNames(modeIds: List<String>): String {
    val classic = stringResource(Res.string.case_picker_mode_classic)
    val elimination = stringResource(Res.string.case_picker_mode_elimination)
    val unknown = stringResource(Res.string.case_picker_mode_unknown)
    val separator = stringResource(Res.string.whodunit_list_separator)
    return modeIds.joinToString(separator) { modeId ->
        when (modeId) {
            WhodunitIds.ClassicVoteModeId.raw -> classic
            WhodunitIds.EliminationModeId.raw -> elimination
            else -> unknown
        }
    }
}

@Composable
private fun dataErrorMessage(error: DataError): String = stringResource(
    when (error) {
        is DataError.NotFound -> Res.string.data_error_not_found
        is DataError.CorruptedData -> Res.string.data_error_corrupted
        is DataError.IoError -> Res.string.data_error_io
        is DataError.DiskFull -> Res.string.data_error_disk_full
        is DataError.PermissionDenied -> Res.string.data_error_permission_denied
        is DataError.Unknown -> Res.string.data_error_unknown
    },
)

private const val COMPACT_FONT_SCALE_LIMIT = 1.3f
private val CASE_TAG_SHAPE = RoundedCornerShape(8.dp)
