package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.ui.theme.DiscordBlurple
import com.example.ui.theme.DiscordCanvas
import com.example.ui.theme.DiscordCyan
import com.example.ui.theme.DiscordDanger
import com.example.ui.theme.DiscordDivider
import com.example.ui.theme.DiscordGold
import com.example.ui.theme.DiscordObsidian
import com.example.ui.theme.DiscordRail
import com.example.ui.theme.DiscordSurface
import com.example.ui.theme.DiscordTextMuted
import com.example.ui.theme.DiscordTextPrimary
import com.example.ui.theme.DiscordTextSecondary
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

private data class LoungeQuestion(
    val prompt: String,
    val options: List<String>,
    val answerIndex: Int,
    val explanation: String
)

private val loungeQuestions = listOf(
    LoungeQuestion("In a standard chess game, which piece can jump over other pieces?", listOf("Bishop", "Knight", "Rook", "Queen"), 1, "The knight moves in an L-shape and can jump over pieces."),
    LoungeQuestion("What does PvP usually stand for?", listOf("Player versus Player", "Power versus Power", "Party versus Party", "Play versus Progress"), 0, "PvP is a match between players."),
    LoungeQuestion("Which game mechanic usually means a character returns after being defeated?", listOf("Crafting", "Respawning", "Trading", "Looting"), 1, "Respawning brings a player back into the game."),
    LoungeQuestion("In RPGs, what does XP commonly mean?", listOf("Extra Power", "Experience Points", "Extreme Play", "Exploration Pass"), 1, "Experience points are commonly used for character progression."),
    LoungeQuestion("Which genre is built around surviving, gathering and crafting?", listOf("Rhythm", "Survival sandbox", "Racing sim", "Fighting"), 1, "Survival sandboxes combine exploration, gathering and crafting."),
    LoungeQuestion("What is a game's HUD?", listOf("A hidden update", "Heads-up display", "High utility damage", "Host user directory"), 1, "The HUD shows useful gameplay information on screen.")
)

private data class LoungeChoicePair(
    val prompt: String,
    val first: String,
    val second: String,
    val rukaTake: String
)

private val loungeChoicePairs = listOf(
    LoungeChoicePair("Would you rather explore a massive abandoned city or a mysterious island?", "Abandoned city", "Mysterious island", "Island. More secrets, fewer suspicious elevators."),
    LoungeChoicePair("Would you rather have unlimited game coins or every game unlocked forever?", "Unlimited game coins", "Every game unlocked", "Every game unlocked. A whole library beats one shiny wallet."),
    LoungeChoicePair("Would you rather fight one giant boss or survive fifty tiny enemies?", "One giant boss", "Fifty tiny enemies", "One giant boss. At least the dramatic music knows where to point."),
    LoungeChoicePair("Would you rather teleport anywhere or pause time for ten seconds?", "Teleport anywhere", "Pause time", "Teleportation. I'm not wasting my ten seconds deciding where to stand."),
    LoungeChoicePair("Would you rather have a perfect memory or learn any skill twice as fast?", "Perfect memory", "Learn skills twice as fast", "Twice as fast. Imagine speedrunning every skill tree."),
    LoungeChoicePair("Would you rather build a floating city or a hidden underground base?", "Floating city", "Underground base", "Underground base. Dramatic lighting, secret doors, immaculate vibes."),
    LoungeChoicePair("Would you rather always find a teammate or always find rare loot?", "A reliable teammate", "Rare loot", "A teammate. Loot can't carry the conversation."),
    LoungeChoicePair("Would you rather hear the game soundtrack everywhere or have a personal theme song?", "Game soundtrack everywhere", "Personal theme song", "Personal theme song. Main-character entrance, obviously.")
)


private data class LoungeEmojiPuzzle(
    val emojis: String,
    val answer: String,
    val aliases: List<String>,
    val hint: String
)

private val loungeEmojiPuzzles = listOf(
    LoungeEmojiPuzzle("🦁 👑", "lion king", listOf("the lion king"), "A ruler of the animal kingdom."),
    LoungeEmojiPuzzle("🕷️ 👨", "spider man", listOf("spiderman"), "A web-slinging superhero."),
    LoungeEmojiPuzzle("🌧️ 🐱 🐶", "raining cats and dogs", listOf("it's raining cats and dogs", "raining cats dogs"), "An expression for very heavy rain."),
    LoungeEmojiPuzzle("⭐ 💣", "star wars", listOf("starwars"), "A galaxy far, far away."),
    LoungeEmojiPuzzle("🧊 👑", "ice queen", listOf("the ice queen"), "A ruler with a very cold personality."),
    LoungeEmojiPuzzle("🐠 🔎", "finding nemo", listOf("findingnemo"), "A little fish gets lost."),
    LoungeEmojiPuzzle("🚢 🧊 💔", "titanic", listOf("the titanic"), "A famous ship and a tragic romance.")
)

@Composable
fun RukaLoungeScreen(
    lastRukaReply: String,
    isRukaWorking: Boolean,
    onSendToRuka: (String) -> Unit
) {
    var activePanel by rememberSaveable { mutableStateOf("PLAY") }
    Column(
        modifier = Modifier.fillMaxSize().background(DiscordCanvas)
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Text("RUKA LOUNGE", color = DiscordCyan, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("A little chaos, a little creativity.", color = DiscordTextPrimary, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Play something, put on a track, or talk to Ruka hands-free.", color = DiscordTextSecondary, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("PLAY", "MUSIC", "VOICE + KARAOKE").forEach { item ->
                    FilterChip(
                        selected = activePanel == item,
                        onClick = { activePanel = item },
                        label = { Text(item) },
                        leadingIcon = {
                            Icon(
                                imageVector = when (item) {
                                    "PLAY" -> Icons.Rounded.SportsEsports
                                    "MUSIC" -> Icons.Rounded.Headphones
                                    else -> Icons.Rounded.Mic
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }
        }

        when (activePanel) {
            "PLAY" -> LoungeGamesPanel(onSendToRuka = onSendToRuka)
            "MUSIC" -> LoungeMusicPanel()
            else -> LoungeVoicePanel(
                lastRukaReply = lastRukaReply,
                isRukaWorking = isRukaWorking,
                onSendToRuka = onSendToRuka
            )
        }
    }
}

@Composable
private fun LoungeGamesPanel(onSendToRuka: (String) -> Unit) {
    var game by rememberSaveable { mutableStateOf("TRIVIA") }
    var questionIndex by rememberSaveable { mutableIntStateOf(0) }
    var score by rememberSaveable { mutableIntStateOf(0) }
    var answeredIndex by rememberSaveable { mutableIntStateOf(-1) }
    var numberTarget by rememberSaveable { mutableIntStateOf((15..85).random()) }
    var numberGuess by rememberSaveable { mutableStateOf("") }
    var numberAttempts by rememberSaveable { mutableIntStateOf(0) }
    var numberFeedback by rememberSaveable { mutableStateOf("I'm thinking of a number from 1 to 100.") }
    var chainInput by rememberSaveable { mutableStateOf("") }
    var chainWords by rememberSaveable { mutableStateOf(listOf<String>()) }
    var chainFeedback by rememberSaveable { mutableStateOf("Start with any word. The next word begins with the last letter of the previous one.") }
    var choicePairIndex by rememberSaveable { mutableIntStateOf(0) }
    var chosenPairSide by rememberSaveable { mutableIntStateOf(-1) }
    var rockWins by rememberSaveable { mutableIntStateOf(0) }
    var rockLosses by rememberSaveable { mutableIntStateOf(0) }
    var rockTies by rememberSaveable { mutableIntStateOf(0) }
    var rockPlayerChoice by rememberSaveable { mutableIntStateOf(-1) }
    var rockRukaChoice by rememberSaveable { mutableIntStateOf(-1) }
    var emojiPuzzleIndex by rememberSaveable { mutableIntStateOf(0) }
    var emojiGuess by rememberSaveable { mutableStateOf("") }
    var emojiSolved by rememberSaveable { mutableStateOf(false) }
    var emojiFeedback by rememberSaveable { mutableStateOf("Decode the emojis. No cheating, detective.") }
    var emojiScore by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            listOf("TRIVIA", "NUMBER DUEL", "WORD CHAIN", "WOULD YOU RATHER", "RPS DUEL", "EMOJI DECODE").forEach { item ->
                FilterChip(selected = game == item, onClick = { game = item }, label = { Text(item) })
            }
        }
        when (game) {
            "TRIVIA" -> {
                val question = loungeQuestions[questionIndex % loungeQuestions.size]
                LoungeCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Column {
                            Text("ARCADE / QUICK TRIVIA", color = DiscordCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Text("Question ${(questionIndex % loungeQuestions.size) + 1} of ${loungeQuestions.size}", color = DiscordTextMuted, style = MaterialTheme.typography.labelSmall)
                        }
                        Surface(color = DiscordRail, shape = CircleShape) {
                            Text("$score pts", color = DiscordGold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(question.prompt, color = DiscordTextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    question.options.forEachIndexed { index, option ->
                        val selected = answeredIndex == index
                        val color = if (selected && index == question.answerIndex) DiscordOnlineSafe else if (selected) DiscordDanger else DiscordRail
                        Surface(
                            color = color.copy(alpha = if (selected) 0.26f else 1f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                if (answeredIndex == -1) {
                                    answeredIndex = index
                                    if (index == question.answerIndex) score += 10
                                }
                            }
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(option, color = DiscordTextPrimary, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                if (selected) Icon(if (index == question.answerIndex) Icons.Rounded.CheckCircle else Icons.Rounded.ExpandMore, contentDescription = null, tint = if (index == question.answerIndex) DiscordOnlineSafe else DiscordDanger)
                            }
                        }
                    }
                    if (answeredIndex >= 0) {
                        Text(
                            if (answeredIndex == question.answerIndex) "Correct. ${question.explanation}" else "Not quite. ${question.explanation}",
                            color = DiscordTextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(onClick = { questionIndex++; answeredIndex = -1 }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple)) {
                            Text(if (questionIndex % loungeQuestions.size == loungeQuestions.lastIndex) "Next round" else "Next question")
                        }
                    }
                    TextButton(onClick = { questionIndex = 0; score = 0; answeredIndex = -1 }, modifier = Modifier.align(Alignment.End)) { Text("Reset score", color = DiscordTextMuted) }
                }
            }
            "NUMBER DUEL" -> LoungeCard {
                Text("NUMBER DUEL", color = DiscordCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text("Try to read Ruka's mind.", color = DiscordTextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(numberFeedback, color = DiscordTextSecondary, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(value = numberGuess, onValueChange = { numberGuess = it.filter(Char::isDigit).take(3) }, label = { Text("Your guess (1–100)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = {
                        val guess = numberGuess.toIntOrNull()
                        if (guess != null && guess in 1..100) {
                            numberAttempts++
                            numberFeedback = when {
                                guess < numberTarget -> "Too low. I'm not even sweating yet. 😌"
                                guess > numberTarget -> "Too high. Recalculate, detective."
                                else -> "You got it in $numberAttempts attempts. Okay, that was clean."
                            }
                            if (guess == numberTarget) numberGuess = ""
                        } else numberFeedback = "Pick a whole number from 1 to 100."
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple)
                ) { Text("Lock in guess") }
                OutlinedButton(onClick = { numberTarget = (1..100).random(); numberAttempts = 0; numberGuess = ""; numberFeedback = "New number. Try again, menace." }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null); Spacer(Modifier.width(6.dp)); Text("New round")
                }
            }
            "WORD CHAIN" -> LoungeCard {
                Text("WORD CHAIN", color = DiscordCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text("Keep the chain alive.", color = DiscordTextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(chainFeedback, color = DiscordTextSecondary, style = MaterialTheme.typography.bodySmall)
                if (chainWords.isNotEmpty()) {
                    Text(chainWords.joinToString("  →  "), color = DiscordGold, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                OutlinedTextField(value = chainInput, onValueChange = { chainInput = it.filter { ch -> ch.isLetter() || ch.isWhitespace() }.take(24) }, label = { Text("Type a word") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(onClick = {
                    val clean = chainInput.trim().lowercase().replace(Regex("\\s+"), " ")
                    val last = chainWords.lastOrNull()?.lastOrNull()
                    when {
                        clean.length < 2 || clean.contains(' ') -> chainFeedback = "Use one word with at least two letters."
                        chainWords.contains(clean) -> chainFeedback = "Already used. No recycling words, sneaky."
                        last != null && clean.first() != last -> chainFeedback = "It needs to start with '$last'. Try again."
                        else -> {
                            chainWords = chainWords + clean
                            chainInput = ""
                            chainFeedback = "Good. Now find a word starting with '${clean.last()}'."
                        }
                    }
                }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple)) { Text("Add to chain") }
                OutlinedButton(onClick = { chainWords = emptyList(); chainInput = ""; chainFeedback = "Fresh chain. You start." }, modifier = Modifier.fillMaxWidth()) { Text("Restart chain") }
            }
            "RPS DUEL" -> LoungeCard {
                val choices = listOf("Rock", "Paper", "Scissors")
                Text("RUKA VS YOU · QUICK DUEL", color = DiscordCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text("Rock, Paper, Scissors", color = DiscordTextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Wins $rockWins  ·  Losses $rockLosses  ·  Ties $rockTies", color = DiscordGold, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    if (rockPlayerChoice < 0) "Choose your move. Ruka is absolutely not planning anything suspicious."
                    else "You: ${choices[rockPlayerChoice]}  ·  Ruka: ${choices[rockRukaChoice]}",
                    color = DiscordTextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (rockPlayerChoice < 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        choices.forEachIndexed { index, choice ->
                            OutlinedButton(
                                onClick = {
                                    val reply = (0..2).random()
                                    rockPlayerChoice = index
                                    rockRukaChoice = reply
                                    when (LoungeGamePolicy.rockPaperScissors(index, reply)) {
                                        LoungeGamePolicy.DuelResult.DRAW -> rockTies++
                                        LoungeGamePolicy.DuelResult.WIN -> rockWins++
                                        LoungeGamePolicy.DuelResult.LOSS -> rockLosses++
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 12.dp)
                            ) { Text(choice) }
                        }
                    }
                } else {
                    val result = when (LoungeGamePolicy.rockPaperScissors(rockPlayerChoice, rockRukaChoice)) {
                        LoungeGamePolicy.DuelResult.DRAW -> "Draw. We're evenly matched. For now."
                        LoungeGamePolicy.DuelResult.WIN -> "You win this round. Don't let it go to your head. 😌"
                        LoungeGamePolicy.DuelResult.LOSS -> "Ruka wins. I shall be accepting apologies in snacks."
                    }
                    Text(result, color = DiscordCyan, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    Button(onClick = { rockPlayerChoice = -1; rockRukaChoice = -1 }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple)) { Text("Play another round") }
                }
                TextButton(onClick = { rockWins = 0; rockLosses = 0; rockTies = 0; rockPlayerChoice = -1; rockRukaChoice = -1 }, modifier = Modifier.align(Alignment.End)) { Text("Reset duel", color = DiscordTextMuted) }
            }
            "EMOJI DECODE" -> {
                val puzzle = loungeEmojiPuzzles[emojiPuzzleIndex % loungeEmojiPuzzles.size]
                LoungeCard {
                    Text("EMOJI DECODER", color = DiscordCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Puzzle ${(emojiPuzzleIndex % loungeEmojiPuzzles.size) + 1} / ${loungeEmojiPuzzles.size}", color = DiscordTextMuted, style = MaterialTheme.typography.labelSmall)
                        Text("$emojiScore pts", color = DiscordGold, fontWeight = FontWeight.Bold)
                    }
                    Text(puzzle.emojis, color = DiscordTextPrimary, style = MaterialTheme.typography.displaySmall)
                    Text(puzzle.hint, color = DiscordTextSecondary, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = emojiGuess,
                        onValueChange = { emojiGuess = it.take(48) },
                        label = { Text("What do the emojis mean?") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (LoungeGamePolicy.matchesAnswer(emojiGuess, puzzle.answer, puzzle.aliases)) {
                                if (!emojiSolved) emojiScore += 10
                                emojiSolved = true
                                emojiFeedback = "Correct! You actually decoded that. Ruka is mildly impressed."
                            } else emojiFeedback = "Not quite. ${puzzle.hint}"
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple)
                    ) { Text("Check answer") }
                    Text(emojiFeedback, color = if (emojiSolved) DiscordOnlineSafe else DiscordTextSecondary, style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = { emojiPuzzleIndex++; emojiGuess = ""; emojiSolved = false; emojiFeedback = "New puzzle. Decode it." },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = DiscordRail)
                    ) { Text("Next puzzle") }
                }
            }
            else -> {
                val pair = loungeChoicePairs[choicePairIndex % loungeChoicePairs.size]
                LoungeCard {
                    Text("WOULD YOU RATHER", color = DiscordCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    Text("Pick your chaos.", color = DiscordTextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(pair.prompt, color = DiscordTextSecondary, style = MaterialTheme.typography.bodyLarge)
                    listOf(pair.first, pair.second).forEachIndexed { index, option ->
                        val selected = chosenPairSide == index
                        Surface(
                            color = if (selected) DiscordBlurple.copy(alpha = 0.28f) else DiscordRail,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { chosenPairSide = index }
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (index == 0) "A" else "B", color = DiscordCyan, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(12.dp))
                                Text(option, color = DiscordTextPrimary, modifier = Modifier.weight(1f))
                                if (selected) Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = DiscordCyan)
                            }
                        }
                    }
                    if (chosenPairSide >= 0) {
                        Text(if (chosenPairSide == 0) "You chose ${pair.first}." else "You chose ${pair.second}.", color = DiscordGold, fontWeight = FontWeight.SemiBold)
                        Text("Ruka's take: ${pair.rukaTake}", color = DiscordTextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    Button(onClick = { choicePairIndex++; chosenPairSide = -1 }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple)) {
                        Text("Next dilemma")
                    }
                }
            }
        }
        OutlinedButton(
            onClick = { onSendToRuka("Let's host a ${game.lowercase()} game in my Discord server. Design a short fun invitation and a simple way for members to participate in the channel I'm working with. Keep your usual personality.") },
            enabled = true,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("Ask Ruka to bring this game to Discord")
        }
        Text("These mini-games run locally in Ruka. Discord-wide multiplayer games can be added through a Discord Activity, which is a separate embedded web-app integration.", color = DiscordTextMuted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun LoungeMusicPanel() {
    val context = LocalContext.current
    val player = remember { MediaPlayer() }
    var playlist by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var trackNames by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var currentIndex by rememberSaveable { mutableIntStateOf(0) }
    var isPreparing by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var durationMs by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableIntStateOf(0) }
    var errorText by remember { mutableStateOf("") }
    var shuffleEnabled by rememberSaveable { mutableStateOf(false) }
    var repeatQueue by rememberSaveable { mutableStateOf(false) }

    fun playAt(index: Int) {
        if (index !in playlist.indices) return
        try {
            currentIndex = index
            isPreparing = true
            isPlaying = false
            ready = false
            durationMs = 0
            positionMs = 0
            errorText = ""
            player.reset()
            player.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            player.setOnPreparedListener { media ->
                durationMs = media.duration.coerceAtLeast(0)
                media.start()
                ready = true
                isPreparing = false
                isPlaying = true
            }
            player.setOnCompletionListener {
                val shuffledCandidate = if (shuffleEnabled && playlist.size > 1) {
                    playlist.indices.filter { it != currentIndex }.random()
                } else null
                val nextIndex = com.example.ui.screens.LoungePlaybackPolicy.nextIndex(
                    currentIndex = currentIndex,
                    playlistSize = playlist.size,
                    shuffle = shuffleEnabled,
                    repeatQueue = repeatQueue,
                    shuffledCandidate = shuffledCandidate
                )
                if (nextIndex >= 0) playAt(nextIndex) else isPlaying = false
            }
            player.setOnErrorListener { _, what, extra ->
                isPreparing = false
                isPlaying = false
                errorText = "This audio file could not be played (decoder $what/$extra)."
                true
            }
            player.setDataSource(context, Uri.parse(playlist[index]))
            player.prepareAsync()
        } catch (error: Exception) {
            isPreparing = false
            isPlaying = false
            errorText = error.message ?: "Unable to open this audio file."
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri -> runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
            playlist = uris.map { it.toString() }
            trackNames = uris.map { uri -> displayName(context, uri) }
            playAt(0)
        }
    }

    DisposableEffect(player) {
        onDispose {
            runCatching { player.stop() }
            player.release()
        }
    }
    LaunchedEffect(isPlaying, ready) {
        while (isPlaying && ready) {
            positionMs = runCatching { player.currentPosition }.getOrDefault(positionMs).coerceAtLeast(0)
            delay(450L)
        }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        LoungeCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = DiscordBlurple.copy(alpha = 0.18f), shape = RoundedCornerShape(16.dp), modifier = Modifier.size(54.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.QueueMusic, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(28.dp)) }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("LOCAL MUSIC PLAYER", color = DiscordCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    Text("Your own queue. No streaming account needed.", color = DiscordTextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(trackNames.getOrNull(currentIndex) ?: "No track selected", color = DiscordTextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (playlist.isEmpty()) "Choose audio files from your device to build a queue." else "Track ${currentIndex + 1} of ${playlist.size}", color = DiscordTextMuted, style = MaterialTheme.typography.labelSmall)
            Slider(
                value = if (durationMs > 0) positionMs.toFloat().coerceIn(0f, durationMs.toFloat()) else 0f,
                onValueChange = { value -> positionMs = value.toInt() },
                onValueChangeFinished = { if (ready) runCatching { player.seekTo(positionMs) } },
                valueRange = 0f..durationMs.coerceAtLeast(1).toFloat(),
                enabled = ready && durationMs > 0
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(positionMs), color = DiscordTextMuted, style = MaterialTheme.typography.labelSmall)
                Text(formatTime(durationMs), color = DiscordTextMuted, style = MaterialTheme.typography.labelSmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilterChip(selected = shuffleEnabled, onClick = { shuffleEnabled = !shuffleEnabled }, label = { Text("Shuffle") })
                FilterChip(selected = repeatQueue, onClick = { repeatQueue = !repeatQueue }, label = { Text("Repeat queue") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { if (currentIndex > 0) playAt(currentIndex - 1) }, enabled = currentIndex > 0, modifier = Modifier.weight(1f)) { Text("Previous") }
                Button(
                    onClick = {
                        when {
                            isPlaying -> { player.pause(); isPlaying = false }
                            ready -> { player.start(); isPlaying = true }
                            playlist.isNotEmpty() -> playAt(currentIndex)
                        }
                    },
                    enabled = playlist.isNotEmpty() && !isPreparing,
                    modifier = Modifier.weight(1.2f),
                    colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple)
                ) {
                    if (isPreparing) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp)); Text(if (isPlaying) "Pause" else "Play")
                }
                OutlinedButton(onClick = { if (currentIndex + 1 < playlist.size) playAt(currentIndex + 1) }, enabled = currentIndex + 1 < playlist.size, modifier = Modifier.weight(1f)) { Text("Next") }
            }
            Button(onClick = { picker.launch(arrayOf("audio/*")) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = DiscordSurface)) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null); Spacer(Modifier.width(8.dp)); Text(if (playlist.isEmpty()) "Choose music" else "Replace queue")
            }
            if (errorText.isNotBlank()) Text(errorText, color = DiscordDanger, style = MaterialTheme.typography.bodySmall)
        }
        if (trackNames.isNotEmpty()) {
            LoungeCard {
                Text("UP NEXT", color = DiscordCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                trackNames.forEachIndexed { index, name ->
                    Surface(color = if (index == currentIndex) DiscordBlurple.copy(alpha = 0.16f) else DiscordRail, shape = RoundedCornerShape(10.dp), onClick = { playAt(index) }, modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (index == currentIndex && isPlaying) Icons.Rounded.VolumeUp else Icons.Rounded.MusicNote, contentDescription = null, tint = if (index == currentIndex) DiscordCyan else DiscordTextMuted, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(name, color = DiscordTextPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            if (index == currentIndex) Text("PLAYING", color = DiscordCyan, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        Text("This player uses audio files you choose from your device. It does not scrape streaming services or bypass their playback rules.", color = DiscordTextMuted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun LoungeVoicePanel(
    lastRukaReply: String,
    isRukaWorking: Boolean,
    onSendToRuka: (String) -> Unit
) {
    val context = LocalContext.current
    var lyrics by rememberSaveable { mutableStateOf("") }
    var voiceDraft by rememberSaveable { mutableStateOf("") }
    var voiceStatus by remember { mutableStateOf("Voice mode is ready when Android speech recognition is available.") }
    var isListening by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }
    var recordingPath by rememberSaveable { mutableStateOf("") }
    var micGranted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    var availableVoices by remember { mutableStateOf<List<Voice>>(emptyList()) }
    var selectedVoiceName by rememberSaveable { mutableStateOf("") }
    var speechRate by rememberSaveable { mutableFloatStateOf(1.0f) }
    var speechPitch by rememberSaveable { mutableFloatStateOf(1.0f) }
    var autoSpeakReplies by rememberSaveable { mutableStateOf(false) }
    var lastAutoSpokenReply by remember { mutableStateOf("") }
    val ttsReadyState = remember { mutableStateOf(false) }
    val tts = remember(context) {
        TextToSpeech(context) { status ->
            ttsReadyState.value = status == TextToSpeech.SUCCESS
        }
    }
    LaunchedEffect(tts, ttsReadyState.value) {
        if (ttsReadyState.value) {
            val languageStatus = runCatching { tts.setLanguage(Locale.getDefault()) }
                .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            ttsReadyState.value = languageStatus >= TextToSpeech.LANG_AVAILABLE
            val installed = runCatching { tts.voices.orEmpty().toList() }.getOrDefault(emptyList())
            val matchingLanguage = installed.filter { it.locale.language == Locale.getDefault().language }
            availableVoices = (matchingLanguage.ifEmpty { installed })
                .sortedWith(compareBy<Voice> { it.isNetworkConnectionRequired }.thenBy { it.name })
                .take(8)
            if (selectedVoiceName.isBlank() || availableVoices.none { it.name == selectedVoiceName }) {
                selectedVoiceName = availableVoices.firstOrNull()?.name.orEmpty()
            }
        }
    }
    LaunchedEffect(tts, availableVoices, selectedVoiceName, speechRate, speechPitch, ttsReadyState.value) {
        if (ttsReadyState.value) {
            availableVoices.firstOrNull { it.name == selectedVoiceName }?.let { tts.voice = it }
            tts.setSpeechRate(speechRate)
            tts.setPitch(speechPitch)
        }
    }
    LaunchedEffect(lastRukaReply, autoSpeakReplies, ttsReadyState.value) {
        if (autoSpeakReplies && ttsReadyState.value && lastRukaReply.isNotBlank() && lastRukaReply != lastAutoSpokenReply) {
            tts.speak(lastRukaReply.take(3500), TextToSpeech.QUEUE_FLUSH, null, "ruka-auto-reply")
            lastAutoSpokenReply = lastRukaReply
        }
    }
    val latestSendToRuka = rememberUpdatedState(onSendToRuka)
    val speechRecognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micGranted = granted
        voiceStatus = if (granted) "Microphone access is ready. Tap the action again." else "Microphone permission was not granted."
    }

    DisposableEffect(tts) {
        onDispose { runCatching { tts.stop() }; tts.shutdown() }
    }
    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: android.os.Bundle?) { isListening = true; voiceStatus = "Listening… speak naturally." }
            override fun onBeginningOfSpeech() { isListening = true }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { isListening = false; voiceStatus = "Processing your voice…" }
            override fun onError(error: Int) {
                isListening = false
                voiceStatus = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "I didn't catch that. Try again, a little closer to the mic."
                    SpeechRecognizer.ERROR_NETWORK -> "Speech recognition needs a working network connection."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The recognizer is busy. Try again in a moment."
                    else -> "Speech recognition stopped (code $error)."
                }
            }
            override fun onResults(results: android.os.Bundle?) {
                isListening = false
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (spoken.isNotBlank()) {
                    voiceDraft = spoken
                    voiceStatus = "Got it. Sending your voice prompt to Ruka…"
                    latestSendToRuka.value(spoken)
                } else voiceStatus = "No clear speech was captured."
            }
            override fun onPartialResults(partialResults: android.os.Bundle?) {
                voiceDraft = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().ifBlank { voiceDraft }
            }
            override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
        })
        onDispose { runCatching { speechRecognizer?.cancel() }; speechRecognizer?.destroy() }
    }
    val latestRecorder = rememberUpdatedState(recorder)
    val latestRecordingState = rememberUpdatedState(isRecording)
    DisposableEffect(Unit) {
        onDispose {
            if (latestRecordingState.value) runCatching { latestRecorder.value?.stop() }
            runCatching { latestRecorder.value?.release() }
        }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        LoungeCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = DiscordCyan.copy(alpha = 0.14f), shape = CircleShape, modifier = Modifier.size(52.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Mic, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(25.dp)) }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("VOICE MODE", color = DiscordCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    Text("Talk instead of typing.", color = DiscordTextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
            Text(voiceStatus, color = DiscordTextSecondary, style = MaterialTheme.typography.bodySmall)
            if (voiceDraft.isNotBlank()) {
                Surface(color = DiscordRail, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(voiceDraft, color = DiscordTextPrimary, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Button(
                onClick = {
                    if (!micGranted) permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    else if (isListening) {
                        runCatching { speechRecognizer?.cancel() }
                        isListening = false
                        voiceStatus = "Listening cancelled. Your unsent voice draft is still here."
                    } else if (speechRecognizer == null) voiceStatus = "Speech recognition isn't available on this Android device."
                    else {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                        }
                        runCatching { speechRecognizer.startListening(intent) }
                            .onFailure { isListening = false; voiceStatus = it.message ?: "Unable to start listening." }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = if (isListening) DiscordDanger else DiscordBlurple)
            ) {
                Icon(if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null)
                Spacer(Modifier.width(8.dp)); Text(if (isListening) "Listening…" else "Speak to Ruka")
            }
            OutlinedButton(
                onClick = {
                    val text = lastRukaReply.ifBlank { "I don't have a recent reply to read yet." }
                    if (ttsReadyState.value) tts.speak(text.take(3500), TextToSpeech.QUEUE_FLUSH, null, "ruka-latest-reply")
                    else voiceStatus = "Android text-to-speech is still initializing or isn't available."
                },
                enabled = lastRukaReply.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.VolumeUp, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("Read Ruka's latest reply aloud")
            }
        }

        LoungeCard {
            Text("RUKA VOICE SETTINGS", color = DiscordCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            Text("Choose an installed Android voice and tune how she sounds.", color = DiscordTextSecondary, style = MaterialTheme.typography.bodySmall)
            if (availableVoices.isEmpty()) {
                Text("No selectable system voices were returned by the current text-to-speech engine.", color = DiscordTextMuted, style = MaterialTheme.typography.bodySmall)
            } else {
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableVoices.forEach { voice ->
                        val voiceLabel = voice.name.substringBefore('#').replace('-', ' ').replace('_', ' ')
                        FilterChip(
                            selected = selectedVoiceName == voice.name,
                            onClick = { selectedVoiceName = voice.name },
                            label = { Text(voiceLabel.take(24)) }
                        )
                    }
                }
                Text("Speech speed · ${"%.2f".format(Locale.US, speechRate)}×", color = DiscordTextSecondary, style = MaterialTheme.typography.labelMedium)
                Slider(value = speechRate, onValueChange = { speechRate = it }, valueRange = 0.75f..1.35f)
                Text("Pitch · ${"%.2f".format(Locale.US, speechPitch)}×", color = DiscordTextSecondary, style = MaterialTheme.typography.labelMedium)
                Slider(value = speechPitch, onValueChange = { speechPitch = it }, valueRange = 0.75f..1.30f)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Automatically read new Ruka replies", color = DiscordTextPrimary, style = MaterialTheme.typography.bodyMedium)
                    Text("Uses the selected device voice.", color = DiscordTextMuted, style = MaterialTheme.typography.labelSmall)
                }
                Switch(checked = autoSpeakReplies, onCheckedChange = { autoSpeakReplies = it })
            }
            OutlinedButton(onClick = { tts.stop(); autoSpeakReplies = false }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Stop, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("Stop speaking")
            }
        }

        LoungeCard {
            Text("KARAOKE / LYRICS LAB", color = DiscordCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            Text("Make something worth singing.", color = DiscordTextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = lyrics,
                onValueChange = { lyrics = it },
                modifier = Modifier.fillMaxWidth().height(170.dp),
                label = { Text("Lyrics, verses or a chorus") },
                placeholder = { Text("Drop a line here…") }
            )
            Button(
                onClick = { onSendToRuka("Write original song lyrics for me. Keep your own playful personality, but make the lyrics coherent, memorable and singable. Give me a title, verses, chorus and a short bridge. Avoid imitating any specific artist. I may want to edit these lyrics: $lyrics") },
                enabled = !isRukaWorking,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple)
            ) { Icon(Icons.Rounded.AutoAwesome, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("Ask Ruka to write a song") }
            OutlinedButton(onClick = {
                if (lyrics.isBlank()) voiceStatus = "Add some lyrics first."
                else if (ttsReadyState.value) tts.speak(lyrics.take(3500), TextToSpeech.QUEUE_FLUSH, null, "ruka-lyrics-read")
                else voiceStatus = "Text-to-speech isn't ready yet."
            }, enabled = lyrics.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.VolumeUp, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("Hear the lyrics")
            }
            Button(
                onClick = {
                    if (!micGranted) permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    else if (!isRecording) {
                        var candidate: MediaRecorder? = null
                        try {
                            val file = File(context.filesDir, "ruka_vocal_${System.currentTimeMillis()}.m4a")
                            val vocalDirectory = File(context.filesDir, "vocal_takes").apply { mkdirs() }
                            val file = File(vocalDirectory, "ruka_vocal_${System.currentTimeMillis()}.m4a")
                            val activeRecorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
                            candidate = activeRecorder
                            activeRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
                            activeRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                            activeRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                            activeRecorder.setAudioEncodingBitRate(128_000)
                            activeRecorder.setAudioSamplingRate(44_100)
                            activeRecorder.setOutputFile(file.absolutePath)
                            activeRecorder.prepare()
                            activeRecorder.start()
                            recorder = activeRecorder
                            recordingPath = file.absolutePath
                            isRecording = true
                            candidate = null
                        } catch (error: Exception) {
                            runCatching { candidate?.reset() }
                            runCatching { candidate?.release() }
                            voiceStatus = error.message ?: "Unable to start vocal recording."
                        }
                    } else {
                        val saved = runCatching { recorder?.stop() }.isSuccess
                        voiceStatus = if (saved && recordingPath.isNotBlank() && File(recordingPath).length() > 1024L) {
                            "Vocal take saved in Ruka's app storage."
                        } else {
                            if (recordingPath.isNotBlank()) runCatching { File(recordingPath).delete() }
                            "That take was too short or couldn't be finalized. Try a longer recording."
                        }
                        runCatching { recorder?.release() }
                        recorder = null
                        isRecording = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = if (isRecording) DiscordDanger else DiscordSurface)
            ) {
                Icon(if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null)
                Spacer(Modifier.width(8.dp)); Text(if (isRecording) "Stop and save vocal take" else "Record a vocal take")
            }
            if (recordingPath.isNotBlank() && !isRecording) {
                OutlinedButton(onClick = {
                    val file = File(recordingPath)
                    if (file.exists()) {
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "audio/mp4"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(share, "Share vocal take"))
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Share vocal take") }
            }
            Text("Ruka can write lyrics, read them aloud, and record a vocal take. Actual AI-generated singing and Discord voice-channel playback need a separate audio-generation and DAVE voice integration.", color = DiscordTextMuted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun LoungeCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DiscordSurface),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

private fun displayName(context: android.content.Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "Audio track"
}

private fun formatTime(milliseconds: Int): String {
    val totalSeconds = (milliseconds / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

private val DiscordOnlineSafe = Color(0xFF23A55A)
