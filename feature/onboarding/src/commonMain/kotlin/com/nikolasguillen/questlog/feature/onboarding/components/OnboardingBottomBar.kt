package com.nikolasguillen.questlog.feature.onboarding.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.nikolasguillen.questlog.core.designsystem.theme.QuestLogPreviews
import com.nikolasguillen.questlog.core.designsystem.theme.QuestLogTheme
import com.nikolasguillen.questlog.core.designsystem.theme.spacing
import com.nikolasguillen.questlog.core.ui.component.CustomPagerIndicator
import com.nikolasguillen.questlog.core.ui.component.CustomTextButton
import com.nikolasguillen.questlog.feature.onboarding.resources.Res
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_back
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_get_started
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_next
import com.nikolasguillen.questlog.feature.onboarding.resources.onboarding_page_position
import org.jetbrains.compose.resources.stringResource

/**
 * Back, the position indicator and Next — which becomes "Get started" on the last page.
 *
 * The side slots share the width equally, so the indicator stays centred whether or not Back is shown.
 *
 * @param pageCount every page of the flow. The pager may hold fewer for now (see `OnboardingUiState.reachablePageCount`),
 * but the indicator, the position read out and the last-page check go by the whole flow.
 *
 * @param showPrimaryAction false hides Next / "Get started" while a page has its own way forward (the sign-in page
 * until it is done). Its slot stays, so the indicator does not move.
 * @param backEnabled false while a page runs something that must not be left mid-way (a sign-in or a restore).
 */
@Composable
internal fun OnboardingBottomBar(
    pagerState: PagerState,
    pageCount: Int,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    showPrimaryAction: Boolean = true,
    backEnabled: Boolean = true
) {
    val spacing = MaterialTheme.spacing
    val isFirstPage = pagerState.currentPage == 0
    val isLastPage = pagerState.currentPage == pageCount - 1
    val positionDescription = stringResource(
        Res.string.onboarding_page_position,
        pagerState.currentPage + 1,
        pageCount
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.large, vertical = spacing.large),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.medium)
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (!isFirstPage) {
                CustomTextButton(
                    onClick = onBack,
                    enabled = backEnabled
                ) {
                    Text(text = stringResource(Res.string.onboarding_back))
                }
            }
        }
        CustomPagerIndicator(
            pagerState = pagerState,
            currentIndicatorColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.outlineVariant,
            pageCount = pageCount,
            modifier = Modifier.semantics { contentDescription = positionDescription }
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            if (showPrimaryAction) {
                Button(onClick = if (isLastPage) onFinish else onNext) {
                    Text(
                        text = stringResource(
                            if (isLastPage) Res.string.onboarding_get_started else Res.string.onboarding_next
                        )
                    )
                }
            }
        }
    }
}

@QuestLogPreviews
@Composable
private fun OnboardingBottomBarPreview() {
    QuestLogTheme {
        OnboardingBottomBar(
            pagerState = rememberPagerState(initialPage = 1) { 4 },
            pageCount = 4,
            onBack = {},
            onNext = {},
            onFinish = {}
        )
    }
}

@QuestLogPreviews
@Composable
private fun OnboardingBottomBarBusyPreview() {
    QuestLogTheme {
        OnboardingBottomBar(
            pagerState = rememberPagerState(initialPage = 1) { 4 },
            pageCount = 4,
            onBack = {},
            onNext = {},
            onFinish = {},
            showPrimaryAction = false,
            backEnabled = false
        )
    }
}
