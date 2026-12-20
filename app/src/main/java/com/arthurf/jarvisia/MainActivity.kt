
package com.arthurf.jarvisia

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

class MainActivity : ComponentActivity() {

    private var tts: TextToSpeech? = null
    private var vozPronta = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tts = TextToSpeech(applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val idioma = tts?.setLanguage(Locale("pt", "BR"))
                vozPronta = idioma != TextToSpeech.LANG_MISSING_DATA &&
                    idioma != TextToSpeech.LANG_NOT_SUPPORTED

                tts?.setSpeechRate(0.90f)
                tts?.setPitch(0.85f)
            }
        }

        setContent {
            TelaJarvis(
                falar = { texto ->
                    if (vozPronta) {
                        tts?.speak(
                            texto,
                            TextToSpeech.QUEUE_FLUSH,
                            null,
                            "jarvis"
                        )
                    }
                }
            )
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
fun TelaJarvis(falar: (String) -> Unit) {

    var mensagem by remember {
        mutableStateOf("Olá, Senhor. Estou aguardando suas instruções.")
    }

    var ouvindo by remember {
        mutableStateOf(false)
    }

    val reconhecimento = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { resultado ->

        ouvindo = false

        if (resultado.resultCode == Activity.RESULT_OK) {
            val texto = resultado.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()

            if (!texto.isNullOrBlank()) {
                mensagem = "Senhor: $texto"
                falar("Entendido, Senhor.")
            } else {
                mensagem = "Não consegui entender. Tente novamente."
            }
        } else {
            mensagem = "Não consegui iniciar o reconhecimento de voz."
        }
    }

    MaterialTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF050A14)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {

                Text(
                    text = "J.A.R.V.I.S",
                    color = Color(0xFF00CFFF),
                    fontSize = 34.sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "ASSISTENTE PESSOAL",
                    color = Color(0xFF80DFFF),
                    fontSize = 12.sp
                )

                Spacer(modifier = Modifier.height(45.dp))

                Box(
                    modifier = Modifier
                        .size(170.dp)
                        .background(
                            Color(0xFF102B46),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "J",
                        color = Color(0xFF00D9FF),
                        fontSize = 90.sp
                    )
                }

                Spacer(modifier = Modifier.height(35.dp))

                Text(
                    text = if (ouvindo) "Estou ouvindo, Senhor..." else "Sistema aguardando",
                    color = Color(0xFF00CFFF),
                    fontSize = 16.sp
                )

                Spacer(modifier = Modifier.height(20.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFF101B2B)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = mensagem,
                        modifier = Modifier.padding(20.dp),
                        color = Color.White,
                        fontSize = 16.sp
                    )
                }

                Spacer(modifier = Modifier.height(30.dp))

                Button(
                    onClick = {
                        ouvindo = true

                        val intent = Intent(
                            RecognizerIntent.ACTION_RECOGNIZE_SPEECH
                        ).apply {
                            putExtra(
                                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                            )
                            putExtra(
                                RecognizerIntent.EXTRA_LANGUAGE,
                                "pt-BR"
                            )
                            putExtra(
                                RecognizerIntent.EXTRA_PROMPT,
                                "Fale com o JARVIS"
                            )
                        }

                        reconhecimento.launch(intent)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF007EA8)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("🎙 FALAR COM JARVIS")
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = {
                        mensagem = "Teste de voz iniciado."
                        falar("Olá, Senhor. Sistemas funcionando.")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("TESTAR VOZ", color = Color(0xFF00CFFF))
                }
            }
        }
    }
}
