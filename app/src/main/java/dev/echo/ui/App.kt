@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package dev.echo.ui

import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.echo.R
import dev.echo.data.local.*
import dev.echo.data.repository.Catalog
import dev.echo.domain.usecase.*
import dev.echo.playback.*
import dev.echo.viewmodel.MainViewModel
import java.util.Locale
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

val Mint = Color(0xFFB4F59D)
val Ink
    @Composable get() = MaterialTheme.colorScheme.onSurface
val Dim
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val Raised
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant
val OnAccent
    @Composable get() = MaterialTheme.colorScheme.onPrimary
val CardShape = RoundedCornerShape(16.dp)
val Accent
    @Composable get() = MaterialTheme.colorScheme.primary

@Stable
class Routes {
    var tab by mutableIntStateOf(0)
    var detail by mutableStateOf<Shelf?>(null)
    var player by mutableStateOf(false)
    var lyrics by mutableStateOf(false)
    var sheet by mutableStateOf("")
    var menu by mutableStateOf<Shelf?>(null)
    var editor by mutableStateOf<Track?>(null)
    var save by mutableStateOf<List<Track>?>(null)
    var wrapped by mutableStateOf(false)
    var settings by mutableStateOf(false)
    var folder by mutableStateOf("")
    var category by mutableStateOf("Playlists")
}

val Nav = staticCompositionLocalOf<Routes> { error("Missing navigation") }
val VM = staticCompositionLocalOf<MainViewModel> { error("Missing view model") }
val DB = compositionLocalOf<Catalog> { error("Missing catalog") }
val Pref = compositionLocalOf<Preferences> { error("Missing preferences") }
val Tint = compositionLocalOf { Color(0xff242424) }
val Active = compositionLocalOf<Track?> { null }

fun clock(ms: Long): String {
    val n = ms.coerceAtLeast(0) / 1000
    return if (n >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", n / 3600, n / 60 % 60, n % 60)
    else String.format(Locale.ROOT, "%d:%02d", n / 60, n % 60)
}

@Composable
fun Art(t: Track?, modifier: Modifier = Modifier, round: Int = 10) {
    val context = LocalContext.current
    val request =
        remember(t?.art) {
            ImageRequest.Builder(context)
                .data(t?.art)
                .memoryCacheKey(t?.art?.toString())
                .placeholder(R.drawable.echo)
                .fallback(R.drawable.echo)
                .error(R.drawable.echo)
                .crossfade(240)
                .build()
        }
    AsyncImage(
        request,
        null,
        modifier.clip(RoundedCornerShape(round.dp)).background(Raised),
        contentScale = ContentScale.Crop,
    )
}

@Composable
fun Btn(icon: ImageVector, label: String, color: Color = Ink, size: Int = 24, click: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    IconButton(
        onClick = click,
        interactionSource = source,
        modifier = Modifier.pressMotion(source),
    ) {
        Icon(icon, label, Modifier.size(size.dp), tint = color)
    }
}

@Composable
fun Modifier.pressMotion(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .84f else 1f, spring(.48f, 520f), label = "Press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier, size: Int = 24) {
    Text(
        text,
        modifier,
        fontSize = size.sp,
        lineHeight = (size + 5).sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    )
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = Dim, size: Int = 13) {
    Text(
        text,
        modifier,
        color = color,
        fontSize = size.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Names(
    title: String,
    sub: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    marquee: Boolean = false,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            title,
            if (marquee) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = if (active) Accent else Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Label(sub, if (marquee) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier)
    }
}

@Composable
fun Chips(labels: List<String>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(labels) { name ->
            val active = name == selected
            Surface(
                onClick = { onSelect(name) },
                shape = CircleShape,
                color = if (active) Accent else Raised,
                contentColor = if (active) OnAccent else Ink,
            ) {
                Text(
                    name,
                    Modifier.padding(horizontal = 17.dp, vertical = 10.dp),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
fun Top(title: String, back: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth()
            .padding(
                start = if (back == null) 20.dp else 4.dp,
                end = 8.dp,
                top = 8.dp,
                bottom = 12.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (back != null) Btn(Icons.AutoMirrored.Rounded.ArrowBack, "Back", click = back)
        Title(title, Modifier.weight(1f), if (back != null) 23 else 30)
        actions()
    }
}

@Composable
fun EchoApp(vm: MainViewModel) {
    val routes = remember { Routes() }
    val data by vm.db.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val id by
        remember { vm.audio.state.map { it.id }.distinctUntilChanged() }
            .collectAsStateWithLifecycle(null)
    val active = data.index[id]
    val context = LocalContext.current
    val theme = prefs.themeName()
    val light = theme == "Light"
    val view = LocalView.current
    SideEffect {
        (context as? android.app.Activity)?.window?.let {
            androidx.core.view.WindowCompat.getInsetsController(it, view).apply {
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = light
            }
        }
    }
    var colors by remember { mutableStateOf(Color(0xff242424) to Mint) }
    LaunchedEffect(active?.art, prefs[Keys.accent], theme) {
        val fixed =
            prefs[Keys.accent]
                ?.takeIf { it.isNotBlank() }
                ?.let { Color(android.graphics.Color.parseColor("#$it")) }
        val palette =
            if (theme == "Artwork")
                active?.art?.bitmap(context, 220)?.let {
                    withContext(Dispatchers.Default) { Palette.from(it).generate() }
                }
            else null
        val dark =
            Color(
                palette?.dominantSwatch?.rgb
                    ?: palette?.darkVibrantSwatch?.rgb
                    ?: 0xff324336.toInt()
            )
        val vibrant = fixed ?: Color(palette?.vibrantSwatch?.rgb ?: Mint.toArgb())
        colors =
            (when (theme) {
                "Light" -> Color(0xffdcebd8)
                "Dark" -> Color(0xff292b30)
                "AMOLED" -> Color.Black
                else -> lerp(dark, Color.Black, if (dark.luminance() > .25f) .64f else .28f)
            }) to
                (if (light) lerp(vibrant, Color.Black, .60f)
                else if (vibrant.luminance() < .42f) lerp(vibrant, Color.White, .56f) else vibrant)
    }
    val tint by animateColorAsState(colors.first, tween(650), label = "Cover tint")
    val accent by animateColorAsState(colors.second, tween(650), label = "Accent")
    val bg =
        when (theme) {
            "Light" -> Color(0xfffafaf7)
            "AMOLED" -> Color.Black
            else -> Color(0xFF121212)
        }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm) { vm.messages.collect { snack.showSnackbar(it) } }
    LaunchedEffect(active) {
        if (active == null) {
            routes.player = false
            routes.lyrics = false
        }
    }
    MaterialTheme(
        colorScheme =
            if (light)
                lightColorScheme(
                    primary = accent,
                    onPrimary = Color.White,
                    background = bg,
                    surface = Color.White,
                    surfaceVariant = Color(0xffe6e9e4),
                    onSurfaceVariant = Color(0xff515650),
                )
            else
                darkColorScheme(
                    primary = accent,
                    onPrimary = Color.Black,
                    background = bg,
                    surface = if (theme == "AMOLED") Color.Black else Color(0xFF181818),
                    surfaceVariant = Color(0xff242424),
                    onSurfaceVariant = Color(0xffb4b5bb),
                    onSurface = Color.White,
                    onBackground = Color.White,
                )
    ) {
        CompositionLocalProvider(
            LocalContentColor provides Ink,
            Nav provides routes,
            VM provides vm,
            DB provides data,
            Pref provides prefs,
            Tint provides tint,
            Active provides active,
        ) {
            SharedTransitionLayout {
                Box(Modifier.fillMaxSize().background(bg).imePadding()) {
                    Scaffold(
                        containerColor = bg,
                        bottomBar = {
                            Column(Modifier.navigationBarsPadding()) {
                                if (active != null)
                                    androidx.compose.animation.AnimatedVisibility(
                                        !routes.player,
                                        enter = fadeIn(),
                                        exit = fadeOut(),
                                    ) {
                                        Mini(
                                            active,
                                            Modifier.sharedElement(
                                                rememberSharedContentState("cover"),
                                                this,
                                                boundsTransform = { _, _ -> spring(.84f, 290f) },
                                            ),
                                        )
                                    }
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                    listOf(
                                            "Home" to Icons.Rounded.Home,
                                            "Search" to Icons.Rounded.Search,
                                            "Library" to Icons.Rounded.LibraryMusic,
                                        )
                                        .forEachIndexed { index, (title, icon) ->
                                            val color =
                                                if (index == routes.tab) Accent
                                                else Dim.copy(alpha = 0.76f)
                                            Column(
                                                Modifier.weight(1f)
                                                    .clickable {
                                                        routes.detail = null
                                                        routes.folder = ""
                                                        routes.tab = index
                                                    }
                                                    .padding(vertical = 7.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                            ) {
                                                Icon(
                                                    icon,
                                                    null,
                                                    tint = color,
                                                    modifier = Modifier.size(27.dp),
                                                )
                                                Text(title, fontSize = 12.sp, color = color)
                                            }
                                        }
                                }
                            }
                        },
                    ) { padding ->
                        Column(Modifier.padding(padding).fillMaxSize()) {
                            val detail = routes.detail
                            if (detail != null) Detail(detail)
                            else
                                when (routes.tab) {
                                    0 -> Home()
                                    1 -> Search()
                                    else -> LibraryScreen()
                                }
                        }
                    }
                    if (routes.wrapped) WrappedScreen()
                    if (routes.settings) SettingsScreen()
                    AnimatedVisibility(
                        routes.player,
                        enter =
                            fadeIn(tween(265)) + slideInVertically(spring(.9f, 320f)) { it / 5 },
                        exit = fadeOut(tween(220)) + slideOutVertically { it / 5 },
                    ) {
                        if (active != null)
                            FullPlayer(
                                active,
                                Modifier.sharedElement(
                                    rememberSharedContentState("cover"),
                                    this,
                                    boundsTransform = { _, _ -> spring(.84f, 290f) },
                                ),
                            )
                    }
                    if (routes.lyrics && active != null) LyricsScreen(active)
                    routes.editor?.let { TagScreen(it) }
                    SnackbarHost(
                        snack,
                        Modifier.align(Alignment.BottomCenter).navigationBarsPadding(),
                    )
                    if (routes.sheet.isNotEmpty()) Sheets(routes.sheet)
                    routes.save?.let { SaveDialog(it) }
                }
            }
        }
    }
}
