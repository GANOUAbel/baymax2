# Baymax

Assistant vocal en Java, « compagnon de santé personnel ». On lui parle, il répond à voix haute.
Tout tourne en local par défaut : reconnaissance vocale, synthèse vocale et LLM.

```
micro ─► filtre 80 Hz ─┬─► débruiteur GTCRN ─► Silero VAD (où sont les phrases ?)
                       └─► mémoire audio ──────► Parakeet (texte de la phrase, son non débruité)
      ─► LLM Ollama (streaming) ─► phrases ─► Supertonic (voix) ─► haut-parleurs
```

| Rôle | Bibliothèque / modèle | Pourquoi |
|---|---|---|
| Nettoyage du son | filtre passe-haut 80 Hz + débruiteur GTCRN (sherpa-onnx) | retire le décalage du micro et le grondement ; le débruiteur aide à trouver les phrases dans le bruit |
| Détection de parole | Silero VAD via [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) | sait quand une phrase commence et finit |
| Reconnaissance vocale | NVIDIA Parakeet TDT 0.6B v3 (int8) | très précis, 25 langues dont français et anglais, rapide sur CPU |
| Cerveau | [LangChain4j](https://github.com/langchain4j/langchain4j) + [Ollama](https://ollama.com) (ou Hugging Face) | mémoire de conversation, streaming, changement de modèle en une ligne |
| Synthèse vocale | Supertonic 3 (int8) via sherpa-onnx | voix neuronale naturelle, 31 langues, 10 voix, plus rapide que le temps réel sur CPU |
| Interface | Swing + [FlatLaf](https://www.formdev.com/flatlaf/) | fenêtre légère avec le visage animé de Baymax |

## Installation

Il faut Java 25+, Maven et [Ollama](https://ollama.com) avec un modèle (`ollama pull gemma3`).

```bash
./scripts/setup.sh          # une seule fois : bibliothèques sherpa-onnx + modèles (~625 Mo)
mvn package                 # construit target/baymax.jar
java -jar target/baymax.jar --check   # vérifie que tout marche (sans rien jouer)
```

## Utilisation

```bash
java -jar target/baymax.jar                 # fenêtre : parlez-lui ou écrivez-lui
java -jar target/baymax.jar --console       # à la voix, dans le terminal
java -jar target/baymax.jar --text          # au clavier dans le terminal, il répond à voix haute
java -jar target/baymax.jar --text --mute   # 100 % texte
java -jar target/baymax.jar --mic-test      # Baymax vous entend mal ? enregistre 6 s et explique pourquoi
```

Dans la fenêtre, le visage montre ce que fait Baymax : yeux mi-clos pendant le chargement, ondes bleues
quand il vous entend, regard qui balaie quand il réfléchit, qui pulse quand il parle, yeux fermés quand
il s'éteint. Le bouton « Micro » coupe l'écoute (il reste possible d'écrire).

Pour l'éteindre, dites « je suis satisfait de mes soins » (ou fermez la fenêtre).

## Ce que fait chaque module (`src/main/java/org/example`)

| Module | Rôle |
|---|---|
| `Main` | lit les options de la ligne de commande et assemble les pièces (fenêtre, terminal, diagnostic) |
| `Baymax` | le chef d'orchestre : écoute, transmet au cerveau, fait parler, gère le micro et l'extinction |
| `BaymaxListener` | ce que Baymax raconte à l'interface (« j'écoute », « je réfléchis », chaque mot de la réponse…) |
| `Diagnostics` / `MicTest` | `--check` vérifie chaque pièce ; `--mic-test` analyse votre voix et donne des conseils |
| `config` | lit les réglages (variables d'environnement, puis `.env`, puis valeurs par défaut) |
| `audio` | le micro, les haut-parleurs, le filtre passe-haut et les niveaux sonores qui animent le visage |
| `stt` | les oreilles : nettoyage du son, détection des phrases (VAD), transcription (Parakeet) |
| `brain` | le cerveau : dialogue avec le LLM et mémoire de la conversation (`Brain`), personnalité et phrases fixes (`Persona`) |
| `tts` | la voix : transforme chaque phrase en son (Supertonic) et la joue pendant qu'il prépare la suivante |
| `text` | découpe la réponse en phrases, nettoie le texte avant de le prononcer, reconnaît le mot d'éveil |
| `models` | trouve les fichiers des modèles, et dit quoi faire s'ils manquent |
| `ui` | la fenêtre (`BaymaxWindow`), le visage animé (`FacePanel`), l'affichage dans le terminal (`ConsoleView`) |

## Si Baymax vous entend mal

1. `java -jar target/baymax.jar --mic-test` : saturation, voix trop faible, pièce bruyante ? Il le dit.
2. `BAYMAX_DEBUG_AUDIO=debug-audio` dans `.env` : chaque phrase entendue est enregistrée en `.wav`
   avec sa transcription dans `debug-audio/transcriptions.txt`, pour réécouter ce que Baymax a reçu.
3. `BAYMAX_DENOISE_MODEL=` (vide) désactive le débruiteur, pour comparer.

## Configuration

Copiez `.env.example` en `.env`. On peut notamment :

- passer en anglais : `BAYMAX_LANG=en` (les modèles de voix et d'écoute sont déjà multilingues) ;
- changer de modèle : `OLLAMA_MODEL=gemma4:e2b`, ou utiliser Hugging Face avec `BAYMAX_LLM=huggingface` et `HF_API_KEY` ;
- exiger le mot d'éveil : `BAYMAX_WAKE_WORD=Baymax` ;
- changer de voix (`BAYMAX_TTS_SPEAKER=0` à `9`) ou la ralentir (`BAYMAX_TTS_SPEED=0.9`).

> Baymax n'est pas un médecin. En cas d'urgence appelez les urgences ou allez consulter. Ceci est juste une application de passe-temps.
