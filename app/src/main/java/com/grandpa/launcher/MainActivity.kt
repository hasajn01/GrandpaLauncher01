
package com.grandpa.launcher

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grandpa.launcher.ui.theme.GrandpaLauncherTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Game(
    val name: String,
    val imageRes: Int
)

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
                HomeScreen()
            }
        }
    }
}

@Composable
fun ClockPanel() {
    var currentTime by remember { mutableStateOf("") }
    var currentDate by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            val now = Date()

            currentTime = SimpleDateFormat(
                "HH:mm",
                Locale.getDefault()
            ).format(now)

            currentDate = SimpleDateFormat(
                "EEEE, d MMMM",
                Locale("ru")
            ).format(now)

            delay(1000)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF263B53)
        )
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = currentTime,
                fontSize = 42.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            Text(
                text = currentDate.replaceFirstChar {
                    it.uppercase()
                },
                fontSize = 18.sp,
                color = Color(0xFFDCE7F2)
            )
        }
    }
}

@Composable
fun HomeScreen() {
    val context = LocalContext.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        val columns = if (maxWidth > 700.dp) 3 else 2

        Column(modifier = Modifier.fillMaxSize()) {
            ClockPanel()

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "Добро пожаловать! 👋",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF263238)
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Выберите любимую игру",
                fontSize = 20.sp,
                color = Color(0xFF607D8B)
            )

            Spacer(modifier = Modifier.height(20.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(games) { game ->
                    GameCard(
                        game = game,
                        onClick = {
                            Toast.makeText(
                                context,
                                "${game.name} — скоро появится!",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = {
                    Toast.makeText(
                        context,
                        "Дополнительные функции скоро появятся",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    text = "⚙ Дополнительно",
                    fontSize = 21.sp
                )
            }
        }
    }
}

@Composable
fun GameCard(
    game: Game,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.5f)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(
            defaultElevation = 5.dp
        )
    ) {
        Image(
            painter = painterResource(id = game.imageRes),
            contentDescription = game.name,
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(20.dp)),
            contentScale = ContentScale.Crop
        )
    }
}
