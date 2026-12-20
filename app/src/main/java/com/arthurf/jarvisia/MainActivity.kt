
package com.arthurf.jarvisia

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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            var mensagem by remember {
                mutableStateOf("Olá, Senhor. JARVIS online.")
            }

            var tts by remember {
                mutableStateOf<TextToSpeech?>(null)
            }

            DisposableEffect(Unit) {
                val engine = TextToSpeech(this@MainActivity) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        tts?.language = Locale("pt", "BR")
                    }
                }
                tts = engine

                onDispose {
                    engine.stop()
                    engine.shutdown()
                }
            }

            val reconhecimento =
                rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { resultado ->
                    if (resultado.resultCode == RESULT_OK) {
                        val fala = resultado.data
                            ?.getStringArrayListExtra(
                                RecognizerIntent.EXTRA_RESULTS
                            )
                            ?.firstOrNull()

                        if (!fala.isNullOrBlank()) {
                            mensagem = "O senhor disse: $fala"
                            tts?.speak(
                                "Entendido, Senhor.",
                                TextToSpeech.QUEUE_FLUSH,
                                null,
                                "jarvis"
                            )
                        }
                    }
                }

            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF080D18)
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
                            fontSize = 32.sp
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = "SISTEMA ONLINE",
                            color = Color(0xFF80DFFF),
                            fontSize = 14.sp
                        )

                        Spacer(modifier = Modifier.height(40.dp))

                        Box(
                            modifier = Modifier
                                .size(150.dp)
                                .background(
                                    Color(0xFF102B46),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "J",
                                color = Color(0xFF00CFFF),
                                fontSize = 70.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(35.dp))

                        Text(
                            text = mensagem,
                            color = Color.White,
                            fontSize = 17.sp
                        )

                        Spacer(modifier = Modifier.height(30.dp))

                        Button(
                            onClick = {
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
                            }
                        ) {
                            Text("FALAR COM JARVIS")
                        }
                    }
                }
            }
        }
    }
}

