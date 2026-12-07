package studio.cluvex.aether.cybermux

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.cluvex.aether.R

/** Shown on every launch: CyberMux channel card, language switch, then the Aether core. */
class CyberMuxSplashActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(LocaleHelper.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF22D3EE))) {
                Splash(
                    lang = LocaleHelper.get(this),
                    onLang = { LocaleHelper.set(this, it); recreate() },
                    onSubscribe = {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/@CyberMux")))
                    },
                    onHub = { startActivity(Intent(this, ToolsActivity::class.java)) },
                    onContinue = {
                        startActivity(Intent().setClassName(this, "studio.cluvex.aether.MainActivity"))
                        finish()
                    }
                )
            }
        }
    }
}

@Composable
private fun Splash(lang: String, onLang: (String) -> Unit, onSubscribe: () -> Unit, onHub: () -> Unit, onContinue: () -> Unit) {
    val t = rememberInfiniteTransition(label = "orb")
    val a by t.animateFloat(0f, 360f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "a")
    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF14204A), Color(0xFF050813))))
            .systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { onLang(if (lang == "en") "fa" else "en") }) {
                Text(if (lang == "en") "فارسی" else "English", color = Color.White)
            }
        }
        Spacer(Modifier.weight(1f))
        Canvas(Modifier.size(150.dp)) {
            val st = Stroke(width = 5f, cap = StrokeCap.Round)
            drawArc(Color(0xFF22D3EE), a, 270f, false, Offset(3f, 3f), Size(size.width - 6, size.height - 6), style = st)
            drawArc(Color(0xFF8B7CF6), -a * 1.4f, 270f, false, Offset(34f, 34f), Size(size.width - 68, size.height - 68), style = st)
            drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFF22D3EE), Color(0xFF6D4DE0))), radius = size.width * 0.17f)
        }
        Spacer(Modifier.height(20.dp))
        Text("CyberMux", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
        Text(stringResource(R.string.cmx_tagline), color = Color(0xFF9DB0D6))
        Spacer(Modifier.weight(1f))
        Button(onClick = onSubscribe, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF2B3D), contentColor = Color.White), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.cmx_subscribe), fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onHub, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.cmx_hub), color = Color.White) }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.cmx_continue)) }
    }
}
