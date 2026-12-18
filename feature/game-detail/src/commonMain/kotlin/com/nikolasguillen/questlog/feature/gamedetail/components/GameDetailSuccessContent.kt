package com.nikolasguillen.questlog.feature.gamedetail.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nikolasguillen.questlog.core.designsystem.theme.QuestLogPreviews
import com.nikolasguillen.questlog.core.designsystem.theme.QuestLogTheme
import com.nikolasguillen.questlog.core.designsystem.theme.spacing
import com.nikolasguillen.questlog.core.ui.component.DescriptionCard
import com.nikolasguillen.questlog.core.ui.component.FullScreenImageViewer
import com.nikolasguillen.questlog.core.ui.component.ImmersiveDetailLayout
import com.nikolasguillen.questlog.core.ui.component.StatusBarProtection
import com.nikolasguillen.questlog.core.ui.model.DescriptionTranslationState
import com.nikolasguillen.questlog.feature.gamedetail.model.GameDetailUiEvent
import com.nikolasguillen.questlog.feature.gamedetail.model.GameDetailUiModel
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.launch

/**
 * The full success content of the Game Detail screen, including the immersive layout and floating action pill.
 */
@Composable
internal fun GameDetailSuccessContent(
    game: GameDetailUiModel,
    descriptionTranslation: DescriptionTranslationState,
    onBackClick: (() -> Unit)?,
    onEvent: (GameDetailUiEvent) -> Unit,
    modifier: Modifier = Modifier,
    onCloseClick: (() -> Unit)? = null
) {
    val headerHeight = 450.dp
    var fullScreenImageIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    val pagerState = rememberPagerState(pageCount = { game.images.size })
    val scope = rememberCoroutineScope()
    val hazeState = rememberHazeState()

    Box(modifier = modifier.fillMaxSize()) {
        ImmersiveDetailLayout(
            title = game.name.asString(),
            onBackClick = onBackClick,
            onCloseClick = onCloseClick,
            headerHeight = headerHeight,
            hazeState = hazeState,
            modifier = Modifier.fillMaxSize(),
            heroContent = { scrollOffsetProvider ->
                GameDetailHeroHeader(
                    images = game.images,
                    scrollOffsetProvider = scrollOffsetProvider,
                    height = headerHeight,
                    pagerState = pagerState,
                    onImageClick = { fullScreenImageIndex = it }
                )
            }
        ) { innerPadding ->
            GameDetailSheetContent(
                game = game,
                descriptionTranslation = descriptionTranslation,
                headerHeight = headerHeight,
                onEvent = onEvent,
                innerPadding = innerPadding
            )
        }

        // Floating Action Pill
        GameDetailActionPill(
            isFavorite = game.isWishlisted,
            onFavoriteClick = { onEvent(GameDetailUiEvent.ToggleFavorite) },
            onManageListClick = { onEvent(GameDetailUiEvent.OpenListSelector) },
            onShareClick = { onEvent(GameDetailUiEvent.ShareGame) },
            hazeState = hazeState,
            modifier = Modifier
                .padding(bottom = MaterialTheme.spacing.large)
                .align(Alignment.BottomCenter)
                // The raw inset, not navigationBarsPadding(): while the navigation suite slides its bar away it
                // reports the system bar as consumed and releases it only when the animation ends, which made the
                // pill jump up by the system bar's height once the bar was gone.
                .padding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).asPaddingValues())
        )

        StatusBarProtection(color = MaterialTheme.colorScheme.surfaceContainer)
    }

    // Full Screen Viewer
    fullScreenImageIndex?.let { index ->
        FullScreenImageViewer(
            images = game.images,
            initialPage = index,
            onDismiss = { fullScreenImageIndex = null },
            onPageChange = { newIndex ->
                // Update the state so rotation keeps the current page
                fullScreenImageIndex = newIndex
                // Sync back to the main pager
                scope.launch {
                    pagerState.scrollToPage(newIndex)
                }
            }
        )
    }
}

/**
 * The scrollable "Sheet" content of the Game Detail screen.
 */
@Composable
private fun GameDetailSheetContent(
    game: GameDetailUiModel,
    descriptionTranslation: DescriptionTranslationState,
    headerHeight: Dp,
    onEvent: (GameDetailUiEvent) -> Unit,
    innerPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val screenHeight = LocalWindowInfo.current.containerDpSize.height

    Column(modifier = modifier.fillMaxSize()) {
        // Initial transparent space to show the hero image.
        // This Spacer doesn't consume touches, so they pass through to the hero background.
        Spacer(modifier = Modifier.height(headerHeight - MaterialTheme.spacing.extraLarge))

        // "Sheet" with the actual content
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = screenHeight)
                .background(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(
                        topStart = MaterialTheme.spacing.extraLarge,
                        topEnd = MaterialTheme.spacing.extraLarge
                    )
                )
                .padding(top = MaterialTheme.spacing.large)
        ) {
            val horizontalPadding = Modifier.padding(horizontal = MaterialTheme.spacing.large)
            // Sheet Header with Title, Rating, and Genres
            GameDetailSheetHeader(
                name = game.name,
                gameType = game.gameType,
                companyInfo = game.companyInfo,
                genres = game.genres,
                modifier = horizontalPadding
            )
            Spacer(modifier = Modifier.height(MaterialTheme.spacing.large))

            // Notifications section
            if (game.isNotificationAvailable) {
                GameDetailNotificationsBanner(
                    isNotificationEnabled = game.isNotificationEnabled,
                    onToggleNotification = { onEvent(GameDetailUiEvent.ToggleReleaseNotification) },
                    modifier = horizontalPadding
                )
            }
            Spacer(modifier = Modifier.height(MaterialTheme.spacing.large))

            // Release Info Card (also carries the platform tile strip)
            GameReleaseInfoCard(availability = game.availability, modifier = horizontalPadding)
            Spacer(modifier = Modifier.height(MaterialTheme.spacing.large))

            // Personal Progress Section
            GameDetailPersonalCard(
                uiModel = game.personalDetails,
                onStatusChange = { onEvent(GameDetailUiEvent.UpdateStatus(it)) },
                onPriorityChange = { onEvent(GameDetailUiEvent.UpdatePriority(it)) },
                onNotesChange = { onEvent(GameDetailUiEvent.UpdateNotes(it)) },
                modifier = horizontalPadding
            )
            Spacer(modifier = Modifier.height(MaterialTheme.spacing.large))

            // Rating Card
            if (game.rating != null) {
                GameRatingCard(rating = game.rating, modifier = horizontalPadding)
                Spacer(modifier = Modifier.height(MaterialTheme.spacing.large))
            }

            // Description
            val descriptionString = game.description.asString()
            if (descriptionString.isNotEmpty()) {
                DescriptionCard(
                    description = descriptionString,
                    translation = descriptionTranslation,
                    onTranslateClick = { onEvent(GameDetailUiEvent.TranslateDescription) },
                    onShowOriginalClick = { onEvent(GameDetailUiEvent.ShowOriginalDescription) },
                    modifier = horizontalPadding.then(Modifier.fillMaxWidth())
                )
                Spacer(modifier = Modifier.height(MaterialTheme.spacing.large))
            }

            if (game.relatedGames.isNotEmpty()) {
                Spacer(modifier = Modifier.height(MaterialTheme.spacing.extraLarge))
                RelatedGamesSection(
                    relatedGames = game.relatedGames,
                    onGameClick = { onEvent(GameDetailUiEvent.NavigateToGame(it)) }
                )
            }

            // Extra padding at the bottom to prevent content from ending up under the pill
            Spacer(modifier = Modifier.height(innerPadding.calculateBottomPadding() + 120.dp))
        }
    }
}

@QuestLogPreviews
@Composable
private fun GameDetailSuccessContentPreview() {
    QuestLogTheme {
        GameDetailSuccessContent(
            game = GameDetailUiModel.getDummy(),
            descriptionTranslation = DescriptionTranslationState.Unavailable,
            onBackClick = {},
            onEvent = {}
        )
    }
}
