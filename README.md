# DreamDock

<img src="assets/DreamDockBlack.png#gh-light-mode-only" alt="Light mode logo" width="650">
<img src="assets/DreamDockWhite.png#gh-dark-mode-only" alt="Dark mode logo" width="650">

## About

![Status](https://img.shields.io/badge/status-active-brightgreen)
![Last Commit](https://img.shields.io/github/last-commit/Tomasz0720/DreamDock)
![Issues](https://img.shields.io/github/issues/Tomasz0720/DreamDock)
![Python](https://img.shields.io/badge/Python-3.12.8-blue)

### Description
TomaszBot is a Retrieval-Augmented Generation (RAG) chatbot with extensive knowledge of Tomasz Puzio's projects, work experience, skills, and education. TomaszBot utilizes Google's Gemini API, with support for local model use (phi3:3.8b).

### How to Run
1. Clone the repository by selecting the green **code** button in GitHub, and copying the repository link.

2. Open a terminal and clone this repository to your local machine using the command:<br>
   ```bash
   git clone https://github.com/Tomasz0720/TomaszBot.git

3. Navigate to the project folder and open it in your preferred IDE that supports Python 3.12.8.

4. Open a terminal and install prerequisites using
   ```bash
   pip install -r requirements.txt

6. Run `build_db.py` in order to create the context base.

7. Open [Google AI Studio](https://aistudio.google.com/prompts/new_chat) and retrieve your free Gemini API key.

8. Create a new file called `.env` with the following contents...

   ```
   GEMINI_API_KEY=[YOUR GEMINI API KEY FROM GOOGLE AI STUDIO]
   ```

9. Run `tomaszbot.py`

10. TomaszBot will run in the terminal.

## Demo Screenshots

Coming soon.

## Future Features
- [ ] Additional knowledge.
- [ ] "Out of the box" installation.
- [ ] Improved model instruction.
- [ ] Memory.
- [ ] Integrate technology from SUSTAIN.
- [ ] Improved response times.
- [ ] Graphical interface.
- [ ] Incorporate into portfolio website.
