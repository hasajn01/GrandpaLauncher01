package com.grandpa.launcher

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grandpa.launcher.ui.theme.GrandpaLauncherTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val SETTINGS_PIN = "1234"

private enum class SlotSymbol(
    val drawableRes: Int,
    val title: String,
    val pay3: Int,
    val pay4: Int,
    val pay5: Int,
    val bonusMultiplier: Int,
    val isWild: Boolean = false,
    val isBonusOnly: Boolean = false
) {
    FRUIT_COCKTAIL(R.drawable.symbol_fruit_cocktail, "Фруктовый коктейль", 200, 1000, 5000, 100),
    COCKTAIL(R.drawable.symbol_cocktail, "Коктейль", 100, 500, 2000, 70, isWild = true),
    WATERMELON(R.drawable.symbol_watermelon, "Арбуз", 30, 100, 500, 50),
    PINEAPPLE(R.drawable.symbol_pineapple, "Ананас", 20, 50, 200, 20),
    APPLE(R.drawable.symbol_apple, "Яблоко", 10, 30, 100, 10),
    LEMON(R.drawable.symbol_lemon, "Лимон", 5, 10, 50, 5),
    PEACH(R.drawable.symbol_peach, "Персик", 3, 5, 20, 3),
    CHERRY(R.drawable.symbol_cherry, "Вишня", 2, 3, 10, 2),
    STRAWBERRY(R.drawable.symbol_strawberry, "Клубника", 0, 0, 0, 0, isBonusOnly = true)
}

private val payingSymbols = SlotSymbol.values().filter { it.pay3 > 0 }
private val reelPool = listOf(
    SlotSymbol.FRUIT_COCKTAIL,
    SlotSymbol.COCKTAIL, SlotSymbol.COCKTAIL,
    SlotSymbol.WATERMELON, SlotSymbol.WATERMELON,
    SlotSymbol.PINEAPPLE, SlotSymbol.PINEAPPLE,
    SlotSymbol.APPLE, SlotSymbol.APPLE, SlotSymbol.APPLE,
    SlotSymbol.LEMON, SlotSymbol.LEMON, SlotSymbol.LEMON,
    SlotSymbol.PEACH, SlotSymbol.PEACH, SlotSymbol.PEACH,
    SlotSymbol.CHERRY, SlotSymbol.CHERRY, SlotSymbol.CHERRY,
    SlotSymbol.STRAWBERRY
)

// Each array describes the row (0 = top, 1 = middle, 2 = bottom) on reels 1..5.
private val paylinePatterns = listOf(
    intArrayOf(1, 1, 1, 1, 1),
    intArrayOf(0, 0, 0, 0, 0),
    intArrayOf(2, 2, 2, 2, 2),
    intArrayOf(0, 1, 2, 1, 0),
    intArrayOf(2, 1, 0, 1, 2),
    intArrayOf(0, 0, 1, 2, 2),
    intArrayOf(2, 2, 1, 0, 0),
    intArrayOf(1, 0, 0, 0, 1),
    intArrayOf(1, 2, 2, 2, 1)
)

data class Game(
    val name: String,
    val imageRes: Int
)

private data class SpinResult(
    val win: Int,
    val winningLines: Set<Int>,
    val winningCells: Set<Int>
)

private fun createReels(): List<SlotSymbol> = List(15) { reelPool.random() }

private fun payout(symbol: SlotSymbol, count: Int): Int = when (count) {
    3 -> symbol.pay3
    4 -> symbol.pay4
    5 -> symbol.pay5
    else -> 0
}

private fun evaluateSpin(
    reels: List<SlotSymbol>,
    activeLineCount: Int,
    betPerLine: Int
): SpinResult {
    var totalWin = 0
    val winningLines = mutableSetOf<Int>()
    val winningCells = mutableSetOf<Int>()

    for (lineIndex in 0 until activeLineCount) {
        val pattern = paylinePatterns[lineIndex]
        var bestPayout = 0
        var bestCount = 0

        for (target in payingSymbols) {
            var count = 0
            for (column in 0 until 5) {
                val symbol = reels[pattern[column] * 5 + column]
                if (symbol == target || symbol.isWild) {
                    count++
                } else {
                    break
                }
            }

            val linePayout = payout(target, count) * betPerLine
            if (linePayout > bestPayout) {
                bestPayout = linePayout
                bestCount = count
            }
        }

        if (bestPayout > 0) {
            totalWin += bestPayout
            winningLines += lineIndex
            for (column in 0 until bestCount) {
                winningCells += pattern[column] * 5 + column
            }
        }
    }

    return SpinResult(totalWin, winningLines, winningCells)
}

private class SlotSounds(context: Context) {
    private val pool: SoundPool
    private val spinId: Int
    private val stopId: Int
    private val winId: Int
    private val bonusId: Int
    private val buttonId: Int

    init {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        pool = SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(attributes)
            .build()
        spinId = pool.load(context, R.raw.slot_spin, 1)
        stopId = pool.load(context, R.raw.slot_stop, 1)
        winId = pool.load(context, R.raw.slot_win, 1)
        bonusId = pool.load(context, R.raw.slot_bonus, 1)
        buttonId = pool.load(context, R.raw.slot_button, 1)
    }

    fun spin(): Int = pool.play(spinId, 0.48f, 0.48f, 1, -1, 1f)
    fun stopSpin(streamId: Int) { if (streamId != 0) pool.stop(streamId) }
    fun stop() = pool.play(stopId, 0.75f, 0.75f, 1, 0, 1f)
    fun win() = pool.play(winId, 0.8f, 0.8f, 1, 0, 1f)
    fun bonus() = pool.play(bonusId, 0.85f, 0.85f, 1, 0, 1f)
    fun button() = pool.play(buttonId, 0.45f, 0.45f, 1, 0, 1f)
    fun release() = pool.release()
}

val games = listOf(
    Game("Fruit Party", R.drawable.fruit_party),
    Game("Resident", R.drawable.resident),
    Game("Crazy Monkey", R.drawable.crazy_monkey),
    Game("Pharaoh", R.drawable.pharaoh),
    Game("Island", R.drawable.island),
    Game("Garage", R.drawable.garage)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GrandpaLauncherTheme {
                LauncherApp()
            }
        }
    }
}

@Composable
fun LauncherApp() {
    val context = LocalContext.current
    var currentScreen by remember { mutableStateOf("home") }
    var showPinDialog by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var balance by remember { mutableStateOf(1000) }

    BackHandler {
        when {
            showPinDialog -> {
                showPinDialog = false
                pinInput = ""
                pinError = false
            }
            showExitDialog -> showExitDialog = false
            currentScreen == "settings" -> currentScreen = "home"
            currentScreen == "about" -> currentScreen = "settings"
            currentScreen == "fruit" -> currentScreen = "home"
            currentScreen == "home" -> showExitDialog = true
        }
    }

    when (currentScreen) {
        "home" -> HomeScreen(
            onSettingsClick = {
                pinInput = ""
                pinError = false
                showPinDialog = true
            },
            onGameClick = { game ->
                if (game.name == "Fruit Party") {
                    currentScreen = "fruit"
                } else {
                    Toast.makeText(context, "${game.name} — скоро появится!", Toast.LENGTH_SHORT).show()
                }
            }
        )

        "fruit" -> FruitCocktailScreen(
            balance = balance,
            onBalanceChange = { balance = it },
            onBack = { currentScreen = "home" }
        )

        "settings" -> SettingsScreen(
            onBack = { currentScreen = "home" },
            onAboutClick = { currentScreen = "about" }
        )

        "about" -> AboutScreen(onBack = { currentScreen = "settings" })
    }

    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = {
                showPinDialog = false
                pinInput = ""
                pinError = false
            },
            title = {
                Text("Введите PIN-код", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { value ->
                            if (value.length <= 4 && value.all { it.isDigit() }) {
                                pinInput = value
                                pinError = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("PIN-код") },
                        placeholder = { Text("4 цифры") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                    )
                    if (pinError) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Неверный PIN-код. Попробуйте ещё раз.",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 14.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = pinInput.length == 4,
                    onClick = {
                        if (pinInput == SETTINGS_PIN) {
                            showPinDialog = false
                            pinInput = ""
                            pinError = false
                            currentScreen = "settings"
                        } else {
                            pinInput = ""
                            pinError = true
                        }
                    }
                ) { Text("Подтвердить") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPinDialog = false
                    pinInput = ""
                    pinError = false
                }) { Text("Отмена") }
            }
        )
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text("Не уходите!", fontSize = 24.sp, fontWeight = FontWeight.Bold) },
            text = { Text("Чтобы продолжить играть, нажмите кнопку ниже.", fontSize = 18.sp) },
            confirmButton = {
                TextButton(onClick = { showExitDialog = false }) {
                    Text("Продолжить", fontSize = 18.sp)
                }
            }
        )
    }
}

@Composable
fun FruitCocktailScreen(
    balance: Int,
    onBalanceChange: (Int) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sounds = remember(context) { SlotSounds(context) }
    DisposableEffect(sounds) {
        onDispose { sounds.release() }
    }

    var soundEnabled by remember { mutableStateOf(true) }
    var reels by remember { mutableStateOf(createReels()) }
    var spinning by remember { mutableStateOf(false) }
    var spinFrame by remember { mutableStateOf(0) }
    var activeLines by remember { mutableStateOf(9) }
    var betPerLine by remember { mutableStateOf(1) }
    var winningLines by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var winningCells by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var lastWin by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf("Удачи! Нажмите START.") }
    var showPaytable by remember { mutableStateOf(false) }
    var showBonus by remember { mutableStateOf(false) }
    var bonusAttempts by remember { mutableStateOf(0) }
    var showRisk by remember { mutableStateOf(false) }

    val totalBet = activeLines * betPerLine

    BackHandler {
        when {
            showPaytable -> showPaytable = false
            showRisk -> showRisk = false
            showBonus -> Unit
            spinning -> Unit
            else -> onBack()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF10243A), Color(0xFF1E4460), Color(0xFF0B1C2C))
                )
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OutlinedButton(
                onClick = {
                    if (soundEnabled) sounds.button()
                    onBack()
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
            ) { Text("← НАЗАД", fontSize = 14.sp) }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "FRUIT COCKTAIL",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFFFFD56A)
                )
                Text("ВИРТУАЛЬНЫЕ МОНЕТЫ", fontSize = 10.sp, color = Color(0xFFB7D9E8))
            }

            OutlinedButton(
                onClick = {
                    soundEnabled = !soundEnabled
                    if (soundEnabled) sounds.button()
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)
            ) { Text(if (soundEnabled) "♫ ЗВУК" else "ЗВУК ВЫКЛ.", fontSize = 12.sp) }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CounterPanel("КРЕДИТ", balance.toString(), Modifier.weight(1f))
            CounterPanel("СТАВКА", totalBet.toString(), Modifier.weight(1f))
            CounterPanel("ВЫИГРЫШ", lastWin.toString(), Modifier.weight(1f))
        }

        Spacer(Modifier.height(12.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF07223B)),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .padding(7.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    for (row in 0 until 3) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            for (column in 0 until 5) {
                                val index = row * 5 + column
                                val symbol = reels[index]
                                val isWinning = index in winningCells && !spinning
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (isWinning) Color(0xFFFFE7A1) else Color(0xFFF9E8BF))
                                        .border(
                                            width = if (isWinning) 3.dp else 1.dp,
                                            color = if (isWinning) Color(0xFFFFB300) else Color(0xFFB78B43),
                                            shape = RoundedCornerShape(9.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        painter = painterResource(symbol.drawableRes),
                                        contentDescription = symbol.title,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(3.dp)
                                            .graphicsLayer {
                                                rotationX = if (spinning) (spinFrame % 2) * 180f else 0f
                                                scaleX = if (spinning) 0.92f else 1f
                                                scaleY = if (spinning) 0.92f else 1f
                                            },
                                        contentScale = ContentScale.Fit
                                    )
                                }
                            }
                        }
                    }
                }

                if (winningLines.isNotEmpty() && !spinning) {
                    Canvas(Modifier.fillMaxSize()) {
                        val cellWidth = size.width / 5f
                        val cellHeight = size.height / 3f
                        winningLines.forEach { lineIndex ->
                            val rows = paylinePatterns[lineIndex]
                            val path = Path()
                            rows.forEachIndexed { column, row ->
                                val x = cellWidth * (column + 0.5f)
                                val y = cellHeight * (row + 0.5f)
                                if (column == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            drawPath(
                                path = path,
                                color = Color(0xFFFFC400).copy(alpha = 0.9f),
                                style = Stroke(width = 5f, cap = StrokeCap.Round)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(7.dp))
        Text(
            text = message,
            color = Color(0xFFFFE39A),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF18354C)),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("АКТИВНЫЕ ЛИНИИ", color = Color(0xFFB7D9E8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf(1, 3, 5, 7, 9).forEach { lines ->
                        FilterChip(
                            selected = activeLines == lines,
                            onClick = {
                                if (!spinning && !showBonus) {
                                    if (soundEnabled) sounds.button()
                                    activeLines = lines
                                    winningLines = emptySet()
                                    winningCells = emptySet()
                                }
                            },
                            label = { Text("$lines", fontSize = 14.sp) },
                            enabled = !spinning && !showBonus
                        )
                    }
                }
                Spacer(Modifier.height(5.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text("СТАВКА НА ЛИНИЮ", color = Color.White, fontSize = 13.sp)
                    Spacer(Modifier.width(14.dp))
                    OutlinedButton(
                        onClick = {
                            if (soundEnabled) sounds.button()
                            betPerLine = (betPerLine - 1).coerceAtLeast(1)
                        },
                        enabled = !spinning && betPerLine > 1,
                        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 2.dp)
                    ) { Text("−", fontSize = 20.sp) }
                    Text("  $betPerLine  ", color = Color(0xFFFFD56A), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    OutlinedButton(
                        onClick = {
                            if (soundEnabled) sounds.button()
                            betPerLine = (betPerLine + 1).coerceAtMost(10)
                        },
                        enabled = !spinning && betPerLine < 10 && totalBet + activeLines <= balance,
                        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 2.dp)
                    ) { Text("+", fontSize = 20.sp) }
                }
            }
        }

        Spacer(Modifier.height(9.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    if (soundEnabled) sounds.button()
                    showPaytable = true
                },
                modifier = Modifier.weight(1f),
                enabled = !spinning && !showBonus
            ) { Text("ВЫПЛАТЫ", fontSize = 12.sp) }

            Button(
                onClick = {
                    if (!spinning && !showBonus && totalBet <= balance) {
                        scope.launch {
                            spinning = true
                            lastWin = 0
                            winningLines = emptySet()
                            winningCells = emptySet()
                            message = "Барабаны вращаются..."
                            val spinStream = if (soundEnabled) sounds.spin() else 0
                            val wager = totalBet
                            val selectedLines = activeLines
                            val selectedBet = betPerLine
                            val finalReels = createReels()

                            repeat(17) {
                                reels = createReels()
                                spinFrame++
                                delay(70)
                            }

                            for (column in 0 until 5) {
                                val stopped = reels.toMutableList()
                                for (row in 0 until 3) {
                                    stopped[row * 5 + column] = finalReels[row * 5 + column]
                                }
                                reels = stopped.toList()
                                if (soundEnabled) sounds.stop()
                                spinFrame++
                                delay(185)
                            }

                            sounds.stopSpin(spinStream)
                            reels = finalReels
                            val result = evaluateSpin(finalReels, selectedLines, selectedBet)
                            onBalanceChange((balance - wager + result.win).coerceAtLeast(0))
                            lastWin = result.win
                            winningLines = result.winningLines
                            winningCells = result.winningCells
                            spinning = false

                            message = when {
                                result.win > 0 -> "ПОЗДРАВЛЯЕМ! ВЫИГРЫШ ${result.win} МОНЕТ!"
                                else -> "Нет выигрышной линии. Попробуйте ещё!"
                            }
                            if (result.win > 0 && soundEnabled) sounds.win()

                            val strawberries = finalReels.count { it == SlotSymbol.STRAWBERRY }
                            if (strawberries >= 3) {
                                bonusAttempts = (strawberries - 2).coerceAtMost(3)
                                delay(350)
                                showBonus = true
                                if (soundEnabled) sounds.bonus()
                            }
                        }
                    }
                },
                modifier = Modifier.weight(2f).height(58.dp),
                enabled = !spinning && !showBonus && !showRisk && totalBet <= balance && balance > 0,
                shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFB52E))
            ) {
                Text("▶  START", fontSize = 21.sp, fontWeight = FontWeight.Black, color = Color(0xFF3A2100))
            }

            OutlinedButton(
                onClick = {
                    if (soundEnabled) sounds.button()
                    betPerLine = minOf(10, (balance / activeLines).coerceAtLeast(1))
                },
                modifier = Modifier.weight(1f),
                enabled = !spinning && balance >= activeLines
            ) { Text("MAX BET", fontSize = 11.sp) }
        }

        if (lastWin > 0 && !showBonus) {
            Spacer(Modifier.height(7.dp))
            OutlinedButton(
                onClick = {
                    if (soundEnabled) sounds.button()
                    showRisk = true
                },
                enabled = !spinning,
                modifier = Modifier.fillMaxWidth()
            ) { Text("RISK — ПОПРОБОВАТЬ УДВОИТЬ ВЫИГРЫШ", fontSize = 13.sp) }
        }

        Spacer(Modifier.weight(1f))
        Text(
            "Только виртуальные монеты • без ставок на деньги",
            color = Color(0xFFB7D9E8),
            fontSize = 11.sp
        )
    }

    if (showPaytable) {
        PaytableDialog(onDismiss = { showPaytable = false })
    }

    if (showBonus) {
        StrawberryBonusDialog(
            reels = reels,
            attempts = bonusAttempts,
            totalBet = totalBet,
            sounds = sounds,
            soundEnabled = soundEnabled,
            onFinish = { bonusWin ->
                onBalanceChange(balance + bonusWin)
                if (bonusWin > 0) lastWin += bonusWin
                message = if (bonusWin > 0) "БОНУС ПРИНЁС $bonusWin МОНЕТ!" else "Бонус завершён. В следующий раз повезёт!"
                showBonus = false
            }
        )
    }

    if (showRisk) {
        RiskDialog(
            currentWin = lastWin,
            sounds = sounds,
            soundEnabled = soundEnabled,
            onTake = { showRisk = false },
            onPick = { playerCard, dealerCard ->
                when {
                    playerCard > dealerCard -> {
                        onBalanceChange(balance + lastWin)
                        lastWin *= 2
                        message = "Карта выше! Выигрыш удвоен до $lastWin."
                        if (soundEnabled) sounds.win()
                    }
                    playerCard < dealerCard -> {
                        onBalanceChange((balance - lastWin).coerceAtLeast(0))
                        lastWin = 0
                        message = "Карта ниже. Риск-раунд проигран."
                        showRisk = false
                        if (soundEnabled) sounds.stop()
                    }
                    else -> {
                        message = "Ничья! Выигрыш сохранён, попробуйте ещё раз."
                    }
                }
            }
        )
    }
}

@Composable
private fun CounterPanel(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(11.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF06192A))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, color = Color(0xFFB7D9E8), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(value, color = Color(0xFFFFD56A), fontSize = 22.sp, fontWeight = FontWeight.Black)
        }
    }
}


@Composable
private fun StrawberryBonusDialog(
    reels: List<SlotSymbol>,
    attempts: Int,
    totalBet: Int,
    sounds: SlotSounds,
    soundEnabled: Boolean,
    onFinish: (Int) -> Unit
) {
    val scope = rememberCoroutineScope()

    // Количество выпавших клубник
    val strawberryCount = (attempts + 2).coerceIn(3, 5)

    // Дополнительный множитель за количество клубник
    val strawberryMultiplier = when (strawberryCount) {
        3 -> 1
        4 -> 2
        else -> 3
    }

    // Три разных фрукта
    var bonusFruits by remember(reels) {
        mutableStateOf(payingSymbols.shuffled().take(3))
    }

    // Создаём колесо из трёх выбранных фруктов и EXIT
    var wheelCards by remember(reels) {
        mutableStateOf(
            List(16) { index ->
                if (index % 4 == 0) {
                    null
                } else {
                    bonusFruits[(index / 4) % 3]
                }
            }
        )
    }

    var totalBonusWin by remember {
        mutableIntStateOf(0)
    }

    var pointerIndex by remember {
        mutableIntStateOf(0)
    }

    var selectedIndex by remember {
        mutableIntStateOf(-1)
    }

    var spinCount by remember {
        mutableIntStateOf(0)
    }

    var isSpinning by remember {
        mutableStateOf(false)
    }

    var finished by remember {
        mutableStateOf(false)
    }

    var resultText by remember {
        mutableStateOf("Крутите колесо!")
    }

    AlertDialog(
        onDismissRequest = {},
        title = {
            Text(
                "🍓 БОНУСНАЯ ИГРА",
                fontSize = 23.sp,
                fontWeight = FontWeight.Black,
                color = Color(0xFF9B2455)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                Text(
                    "КЛУБНИК ВЫПАЛО: $strawberryCount",
                    fontWeight = FontWeight.Black,
                    fontSize = 16.sp,
                    color = Color(0xFF9B2455)
                )

                Text(
                    "МНОЖИТЕЛЬ БОНУСА: ×$strawberryMultiplier",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color(0xFFB36B00)
                )

                Spacer(Modifier.height(12.dp))

                Text(
                    "ВАШИ БОНУСНЫЕ ФРУКТЫ",
                    fontWeight = FontWeight.Black,
                    fontSize = 14.sp,
                    color = Color(0xFF9B2455)
                )

                Spacer(Modifier.height(8.dp))

                // ТРИ РАЗНЫХ ФРУКТА
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    bonusFruits.forEach { symbol ->

                        Card(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(width = 85.dp, height = 92.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = Color(0xFFFFE8AE)
                            )
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Image(
                                    painter = painterResource(symbol.drawableRes),
                                    contentDescription = symbol.title,
                                    modifier = Modifier.size(49.dp),
                                    contentScale = ContentScale.Fit
                                )

                                Text(
                                    "×${symbol.bonusMultiplier * strawberryMultiplier}",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color(0xFF9B2455)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    "БОНУСНЫЙ ВЫИГРЫШ: $totalBonusWin",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )

                Text(
                    "ВРАЩЕНИЙ: $spinCount",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )

                Spacer(Modifier.height(15.dp))

                // КОЛЕСО
                Box(
                    modifier = Modifier
                        .size(300.dp)
                        .background(
                            Color(0xFF54213A),
                            RoundedCornerShape(150.dp)
                        )
                        .border(
                            5.dp,
                            Color(0xFFFFD56A),
                            RoundedCornerShape(150.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {

                    val radius = 105.0

                    wheelCards.forEachIndexed { index, symbol ->

                        val angle =
                            index * 2.0 * Math.PI / wheelCards.size -
                                    Math.PI / 2.0

                        val x = (radius * kotlin.math.cos(angle)).dp
                        val y = (radius * kotlin.math.sin(angle)).dp

                        val highlighted = if (isSpinning) {
                            pointerIndex == index
                        } else {
                            selectedIndex == index
                        }

                        Card(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .offset(x = x, y = y)
                                .size(54.dp)
                                .border(
                                    width = if (highlighted) 4.dp else 1.dp,
                                    color = if (highlighted) {
                                        Color(0xFFFFD000)
                                    } else {
                                        Color(0xFFB78B43)
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (highlighted) {
                                    Color(0xFFFFD56A)
                                } else {
                                    Color(0xFFFFE8AE)
                                }
                            )
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                if (symbol == null) {
                                    Text(
                                        "EXIT",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color(0xFFB3261E)
                                    )
                                } else {
                                    Image(
                                        painter = painterResource(
                                            symbol.drawableRes
                                        ),
                                        contentDescription = symbol.title,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(4.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                }
                            }
                        }
                    }

                    // ЦЕНТР КОЛЕСА
                    Card(
                        modifier = Modifier.size(88.dp),
                        shape = RoundedCornerShape(50.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFFFFD56A)
                        )
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "🍓",
                                fontSize = 36.sp
                            )
                        }
                    }
                }

                Spacer(Modifier.height(15.dp))

                Text(
                    resultText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF9B2455)
                )
            }
        },
        confirmButton = {

            if (!finished) {

                Button(
                    enabled = !isSpinning,
                    onClick = {
                        scope.launch {

                            isSpinning = true
                            selectedIndex = -1

                            // Выбираем три новых разных фрукта
                            val nextFruits =
                                payingSymbols.shuffled().take(3)

                            bonusFruits = nextFruits

                            // Обновляем колесо под новые фрукты
                            val allFruits = payingSymbols.shuffled()

                            val shuffledWheel = buildList<SlotSymbol> {
                                repeat(4) {
                                    addAll(allFruits)
                                }
                            }.shuffled()

                            val nextWheelCards = buildList<SlotSymbol?> {
                                var fruitIndex = 0

                                repeat(16) { index ->
                                    if (index % 4 == 0) {
                                        add(null)
                                    } else {
                                        add(shuffledWheel[fruitIndex])
                                        fruitIndex++
                                    }
                                }
                            }
                            wheelCards = nextWheelCards

                            val spinStream = if (soundEnabled) {
                                sounds.spin()
                            } else {
                                0
                            }

                            // Выбираем сектор остановки
                            val targetIndex =
                                nextWheelCards.indices.random()

                            // Пять полных оборотов
                            val totalSteps =
                                nextWheelCards.size * 5 + targetIndex

                            // Вращение с постепенным замедлением
                            for (step in 0..totalSteps) {

                                pointerIndex =
                                    step % nextWheelCards.size

                                delay(30L + step * 2L)
                            }

                            if (soundEnabled) {
                                sounds.stopSpin(spinStream)
                            }

                            pointerIndex = targetIndex
                            selectedIndex = targetIndex

                            val selectedSymbol =
                                nextWheelCards[targetIndex]

                            if (selectedSymbol == null) {

                                // EXIT завершает бонус
                                finished = true

                                resultText =
                                    "EXIT! БОНУС ЗАВЕРШЁН!"

                                if (soundEnabled) {
                                    sounds.stop()
                                }

                            } else {

                                // Множитель конкретного фрукта
                                spinCount++

                                val prize = if (selectedSymbol in bonusFruits) {
                                    val fruitMultiplier = selectedSymbol.bonusMultiplier
                                    val finalMultiplier = fruitMultiplier * strawberryMultiplier

                                    totalBet * finalMultiplier
                                } else {
                                    0
                                }

                                totalBonusWin += prize

                                resultText = if (prize > 0) {
                                    "${selectedSymbol.title}: +$prize монет!"
                                } else {
                                    "${selectedSymbol.title}: нет выигрыша. Крутим дальше!"
                                }
                            }

                            isSpinning = false
                        }
                    }
                ) {
                    Text("▶ КРУТИТЬ КОЛЕСО")
                }

            } else {

                Button(
                    onClick = {
                        onFinish(totalBonusWin)
                    }
                ) {
                    Text("ЗАБРАТЬ ВЫИГРЫШ")
                }
            }
        }
    )
}


@Composable
private fun RiskDialog(
    currentWin: Int,
    sounds: SlotSounds,
    soundEnabled: Boolean,
    onTake: () -> Unit,
    onPick: (playerCard: Int, dealerCard: Int) -> Unit
) {
    var dealerCard by remember { mutableStateOf((2..14).random()) }
    var resultText by remember { mutableStateOf("Выберите одну из четырёх карт. Старшая карта удваивает выигрыш.") }
    var resolved by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onTake,
        title = { Text("🃏 РИСК-ИГРА", fontSize = 23.sp, fontWeight = FontWeight.Black) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Текущий выигрыш: $currentWin монет", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("Карта дилера", fontSize = 13.sp)
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF1F7)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        cardName(dealerCard),
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp),
                        fontSize = 27.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF182A3A)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(resultText, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(4) { index ->
                        OutlinedButton(
                            enabled = !resolved,
                            onClick = {
                                if (soundEnabled) sounds.button()
                                val playerCard = (2..14).random()
                                resultText = "Ваша карта: ${cardName(playerCard)}"
                                onPick(playerCard, dealerCard)
                                if (playerCard < dealerCard) {
                                    resolved = true
                                } else {
                                    dealerCard = (2..14).random()
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Text("${index + 1} 🂠", fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onTake) { Text("ЗАБРАТЬ ВЫИГРЫШ") }
        }
    )
}

private fun cardName(value: Int): String = when (value) {
    11 -> "Валет"
    12 -> "Дама"
    13 -> "Король"
    14 -> "Туз"
    else -> value.toString()
}

@Composable
private fun PaytableDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ТАБЛИЦА ВЫПЛАТ", fontSize = 22.sp, fontWeight = FontWeight.Black) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 430.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text("Коэффициент умножается на ставку одной линии.", fontSize = 12.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("СИМВОЛ", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    Text("3 • 4 • 5", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
                payingSymbols.forEach { symbol ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Image(
                                painter = painterResource(symbol.drawableRes),
                                contentDescription = symbol.title,
                                modifier = Modifier.size(42.dp),
                                contentScale = ContentScale.Fit
                            )
                            Text(symbol.title, fontSize = 12.sp)
                        }
                        Text("${symbol.pay3} / ${symbol.pay4} / ${symbol.pay5}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Divider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.drawable.symbol_strawberry),
                        contentDescription = "Клубника",
                        modifier = Modifier.size(42.dp),
                        contentScale = ContentScale.Fit
                    )
                    Text("3 и более клубник на поле запускают бонус.", fontSize = 12.sp)
                }
                Text("Коктейль работает как Wild и может заменять другие символы.", fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("ЗАКРЫТЬ") } }
    )
}

@Composable
fun ClockPanel() {
    var currentTime by remember { mutableStateOf("") }
    var currentDate by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            val now = Date()
            currentTime = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
            currentDate = SimpleDateFormat("EEEE, d MMMM", Locale("ru")).format(now)
            delay(1000)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF263B53))
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(currentTime, fontSize = 42.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(
                currentDate.replaceFirstChar { it.uppercase() },
                fontSize = 18.sp,
                color = Color(0xFFDCE7F2)
            )
        }
    }
}

@Composable
fun HomeScreen(
    onSettingsClick: () -> Unit,
    onGameClick: (Game) -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().padding(24.dp)
    ) {
        val columns = if (maxWidth > 700.dp) 3 else 2
        Column(Modifier.fillMaxSize()) {
            ClockPanel()
            Spacer(Modifier.height(24.dp))
            Text("Добро пожаловать! 👋", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Color(0xFF263238))
            Spacer(Modifier.height(8.dp))
            Text("Выберите любимую игру", fontSize = 20.sp, color = Color(0xFF607D8B))
            Spacer(Modifier.height(20.dp))
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(columns),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(games.size) { index ->
                    val game = games[index]
                    GameCard(game = game, onClick = { onGameClick(game) })
                }
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onSettingsClick,
                modifier = Modifier.fillMaxWidth().height(64.dp),
                shape = RoundedCornerShape(20.dp)
            ) {
                Text("⚙ Дополнительно", fontSize = 21.sp)
            }
        }
    }
}

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onAboutClick: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Text("Дополнительно ⚙", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Color(0xFF263238))
        Text("Дополнительные возможности планшета", fontSize = 18.sp, color = Color(0xFF607D8B))
        Button(
            onClick = {
                try {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS))
                } catch (e: Exception) {
                    Toast.makeText(context, "Не удалось открыть настройки", Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier.fillMaxWidth().height(65.dp),
            shape = RoundedCornerShape(18.dp)
        ) { Text("⚙ Настройки планшета", fontSize = 20.sp) }
        OutlinedButton(
            onClick = onAboutClick,
            modifier = Modifier.fillMaxWidth().height(65.dp),
            shape = RoundedCornerShape(18.dp)
        ) { Text("ℹ О лаунчере", fontSize = 20.sp) }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().height(65.dp),
            shape = RoundedCornerShape(18.dp)
        ) { Text("← На главный экран", fontSize = 20.sp) }
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("GrandpaLauncher", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color(0xFF263B53))
        Spacer(Modifier.height(16.dp))
        Text("Версия 1.0", fontSize = 22.sp)
        Spacer(Modifier.height(12.dp))
        Text(
            "Простой игровой лаунчер для удобного использования планшета.",
            fontSize = 18.sp,
            color = Color(0xFF607D8B)
        )
        Spacer(Modifier.height(40.dp))
        Button(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().height(65.dp),
            shape = RoundedCornerShape(18.dp)
        ) { Text("← Назад", fontSize = 20.sp) }
    }
}

@Composable
fun GameCard(game: Game, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().aspectRatio(1.5f).clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
    ) {
        Image(
            painter = painterResource(id = game.imageRes),
            contentDescription = game.name,
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)),
            contentScale = ContentScale.Crop
        )
    }
}
