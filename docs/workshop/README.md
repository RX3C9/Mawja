# ورشة المخترع · Inventor Workshop

A dashboard and a scheduled engine that invent features for Mawja that no video or download app has yet,
check every idea against prior art (GitHub, F-Droid, rival release pages, arXiv), score it, and remember it.
Everything runs on free platforms: GitHub Actions, the Gemini free tier and GitHub Pages.

| Path | What |
| --- | --- |
| `tools/workshop/` | The engine (Node 20, no dependencies). `node --test` inside it runs the unit tests. |
| `tools/workshop/workshop.config.json` | Target repo, model, competitors, thresholds. Change `"repo"` to point it at another project. |
| `docs/workshop/index.html` (+ `workshop.css`, `workshop.js`) | The dashboard. Vanilla HTML/CSS/JS, no CDN, Arabic by default with an English toggle. |
| `docs/workshop/ideas.json` | Seed memory: 12 starting inventions (`seed: true`, `status: "seed"`). The live memory lives on the `workshop-data` branch. |
| `docs/workshop/workshop.yml.txt` | A copy of the workflow, for adding it through the GitHub website (see step 1). |
| `docs/index.html` | The official Mawja website. Pages publishes it together with the dashboard at `/workshop/`. |

## What Omar does once (manual steps)

The automation cannot do these, because they need the repository owner's account.

1. **Add the workflow through the website.** Pushes from automation cannot create files under `.github/workflows/`.
   On GitHub open **RX3C9/Mawja → Add file → Create new file**, name it `.github/workflows/workshop.yml`,
   paste the whole content of `docs/workshop/workshop.yml.txt`, and commit to `main`.
   (If the snapshot sync replaces `main`, make sure the sync keeps `.github/workflows/workshop.yml`.)
2. **Add the Gemini key as a secret.** Get a free key at <https://aistudio.google.com/apikey>, then
   **Settings → Secrets and variables → Actions → New repository secret**, name `GEMINI_API_KEY`, paste the key.
   Without it the workshop still runs the radar but invents nothing.
3. **Turn on Pages from Actions.** **Settings → Pages → Build and deployment → Source: GitHub Actions.**
   The site then appears at `https://rx3c9.github.io/Mawja/` and the dashboard at `https://rx3c9.github.io/Mawja/workshop/`.
4. **Let Actions open pull requests.** **Settings → Actions → General → Workflow permissions**: choose
   **Read and write permissions** and tick **Allow GitHub Actions to create and approve pull requests**.
   Without this the workshop drafts prototypes in dry-run only (no branch, no PR).
5. Optional: run it once now from **Actions → Inventor Workshop → Run workflow** (tick *Dry run* for a first look).

Optional, to target another repo (for example Kashif): set the workflow input `repo`, or change `"repo"` in
`workshop.config.json`, and add a `WORKSHOP_TOKEN` secret (a fine-grained token with Contents and Pull requests
write on that repo).

## How a run works

Every 6 hours (`23 */6 * * *` UTC) the workflow:

1. Restores memory from the `workshop-data` branch (first run: copies `docs/workshop/ideas.json`), merging in any new seed ideas.
2. Reads issues: owner decisions (`[workshop:approve|reject|evolve] <id>`) and crash reports.
3. Updates the competitor radar (NewPipe, Seal, LibreTube, PipePipe, yt-dlp, IDM+) and the crash radar.
4. Invents ideas with Gemini, drops duplicates, runs the critic, searches prior art, evolves ideas that already exist, and scores novelty, usefulness and feasibility.
5. For the best idea at or above 85 (or one you approved) it opens a **draft** PR with files only under `prototypes/workshop/<slug>/`. Nothing reaches the app without your review.
6. Saves memory to `workshop-data`, then publishes `docs/` plus the fresh `ideas.json` to Pages.

## Deciding on ideas

On the dashboard every idea has **وافق / Approve**, **طوّر أكتر / Evolve** and **ارفض / Reject**. Each opens a
prefilled GitHub issue titled `[workshop:<action>] <id> — <title>`. Add a note above the `---` line if you like,
then submit. The next run reads it, updates the idea and learns from it. Approved ideas get a draft prototype.

The dashboard loads both `./ideas.json` (the copy Pages published) and
`https://raw.githubusercontent.com/RX3C9/Mawja/workshop-data/ideas.json`, and shows whichever is newer.

## Local preview

```sh
cd docs && python3 -m http.server 8000
# open http://localhost:8000/ and http://localhost:8000/workshop/
node tools/workshop/src/run.js --offline --dry-run --memory /tmp/ideas.json --seed docs/workshop/ideas.json
```
