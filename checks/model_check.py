"""Small host-side example check. Requires litert-lm-api 0.21.0 and the model file."""
import argparse
import json
from pathlib import Path
import re
import tempfile
import litert_lm as lm


def request(goal, controls, read_only):
    src = (Path(__file__).resolve().parents[1] / "app/src/main/java/dev/redride/Guide.kt").read_text()
    task = src.split('const val system = """', 1)[1].split('"""', 1)[0]
    query = src.split('const val reading = "', 1)[1].split('"', 1)[0]
    scroll = json.loads(re.search(r'system \+ (".*")', src).group(1))
    if read_only:
        instruction, obj = query, dict(labels=[name for name, _ in controls], question=goal)
    else:
        rows = []
        scrolling = False
        for index, (name, actions) in enumerate(controls, 1):
            row = [name]
            for action in actions.split():
                step = dict(action=action, id=index)
                if action == "type":
                    step["text"] = "<words>"
                if action in ("forward", "backward"):
                    scrolling = True
                row.append(step)
            rows.append(row)
        instruction = task + (scroll if scrolling else "")
        obj = dict(screen=rows, recentSteps=[], goal=goal)
    return instruction + "\n\n" + json.dumps(obj, separators=(",", ":"), ensure_ascii=False)


def run(path):
    tasks = [
        ("Tap Search", [("Cancel", "tap"), ("Search", "tap")], dict(action="tap", id=2)),
        ("Open the timer tab", [("Alarm", "tap"), ("Clock", "tap"), ("Timer", "tap"), ("Stopwatch", "tap")], dict(action="tap", id=3)),
        ("Find the word red", [("Search here", "type"), ("Cancel", "tap")], dict(action="type", id=1, text="red")),
        ("What time is the alarm?", [("Alarm", ""), ("08:30", ""), ("Add alarm", "tap")], "08:30"),
        ("Tap Search", [("Cancel", "tap"), ("Close", "tap"), ("Search", "tap")], dict(action="tap", id=3)),
        ("Open Gallery", [("Gallery", "tap"), ("Recents", "tap"), ("Camera", "tap")], dict(action="tap", id=1)),
        ("Type flowers in Search", [("Home", "tap"), ("Search", "type"), ("Filters", "tap")], dict(action="type", id=2, text="flowers")),
        ("Scroll down", [("List", "forward backward"), ("Filter", "tap")], dict(action="forward", id=1)),
        ("Scroll up", [("Settings", "tap"), ("List", "forward backward"), ("Filter", "tap")], dict(action="backward", id=2)),
    ]
    hits = 0
    with tempfile.TemporaryDirectory() as cache, lm.Engine(str(path), backend=lm.Backend.CPU(thread_count=4),
            max_num_tokens=4096, cache_dir=cache) as engine:
        for goal, screen, expected in tasks:
            read_only = isinstance(expected, str)
            sample = lm.SamplerConfig(top_k=5, top_p=.9, temperature=.15, seed=42)
            with engine.create_conversation(sampler_config=sample, max_output_tokens=160, automatic_tool_calling=False) as turn:
                answer = str(turn.send_message(request(goal, screen, read_only))).strip()
            try:
                ok = expected in answer if read_only else json.loads(answer) == expected
            except ValueError:
                ok = False
            print("PASS" if ok else "MISS", goal, answer, flush=True)
            hits += int(ok)
    print(f"Matched {hits}/{len(tasks)} synthetic examples.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("model", type=Path)
    run(parser.parse_args().model.resolve())
