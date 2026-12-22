"""Double-click to convert FLAC and Opus files, or run with file/folder arguments."""
import argparse
import base64
import json
from mutagen.ogg import OggPage
import os
from pathlib import Path
import queue
import re
from mutagen import MutagenError
from mutagen.flac import FLAC, Picture
from mutagen.oggopus import OggOpus
from mutagen.id3 import ID3, APIC, COMM, TXXX, USLT, Frames
import shutil
import subprocess
import sys
import tempfile
import threading


QUALITY = {
    "Highest quality  ·  V0": ["-q:a", "0"],
    "Smaller files  ·  V2": ["-q:a", "2"],
    "Fixed bitrate  ·  320 kbps": ["-b:a", "320k"],
}


def encoder():
    if path := shutil.which("ffmpeg"):
        return path
    for folder in (os.getenv("LOCALAPPDATA"), Path.home() / "AppData/Local"):
        if folder:
            local = Path(folder) / "Programs/turbodownloader/resources/bin/ffmpeg.exe"
            if local.is_file():
                return str(local)
    return None


def copy_tags(src, output):
    source = FLAC(src) if src.suffix.lower() == ".flac" else OggOpus(src)
    pictures = list(source.pictures) if isinstance(source, FLAC) else []
    # Opus stores FLAC picture blocks in base64 Vorbis comments.
    if isinstance(source, OggOpus) and source.tags:
        for encoded in source.tags.get("metadata_block_picture", []):
            pictures.append(Picture(base64.b64decode(encoded)))
        for i, encoded in enumerate(source.tags.get("coverart", [])):
            pic = Picture()
            pic.data = base64.b64decode(encoded)
            types = source.tags.get("coverartmime", [])
            pic.mime = types[i] if i < len(types) else (
                "image/png" if pic.data.startswith(b"\x89PNG") else "image/jpeg")
            pic.type = 3
            pictures.append(pic)
    tags = ID3()
    fields = {
        "title": "TIT2", "artist": "TPE1", "album": "TALB", "albumartist": "TPE2",
        "genre": "TCON", "composer": "TCOM", "conductor": "TPE3", "remixer": "TPE4",
        "date": "TDRC", "year": "TDRC", "originaldate": "TDOR", "copyright": "TCOP",
        "organization": "TPUB", "label": "TPUB", "isrc": "TSRC", "bpm": "TBPM",
        "lyricist": "TEXT", "language": "TLAN", "grouping": "TIT1", "subtitle": "TIT3",
        "tracknumber": "TRCK", "discnumber": "TPOS", "encodedby": "TENC",
    }
    lyrics = []
    values = {}
    # Keep original Vorbis fields as well, including repeated values and full dates.
    for key, value in source.tags or []:
        name = re.sub(r"[\s_-]", "", key.lower())
        if isinstance(source, OggOpus) and name in ("metadatablockpicture", "coverart", "coverartmime"):
            continue
        values.setdefault(name, []).append(value)
        desc = key
        index = 1
        while "TXXX:" + desc in tags:
            index += 1
            desc = f"{key} [{index}]"
        tags.add(TXXX(encoding=1, desc=desc, text=[value]))
        if name.startswith(("lyrics", "syncedlyrics", "synchronizedlyrics",
                            "unsyncedlyrics", "unsynchronizedlyrics", "lrc")) and value.strip():
            lyrics.append(value)
    for name, frame in fields.items():
        if name not in values or frame in tags:
            continue
        text = values[name]
        if name in ("tracknumber", "discnumber") and "/" not in text[0]:
            unit = name[:-6]
            total = values.get(unit + "total") or values.get("total" + unit + "s")
            if total:
                text = [text[0] + "/" + total[0]]
        tags.add(Frames[frame](encoding=1, text=text))
    if "comment" in values:
        tags.add(COMM(encoding=1, lang="eng", desc="", text=values["comment"]))
    # Vinyl reads the first USLT as text, including inline LRC timestamps.
    lyrics.sort(key=lambda text: not re.search(r"\[\d+:\d\d", text))
    if lyrics:
        tags.add(USLT(encoding=1, lang="eng", desc="", text=lyrics[0]))
    for i, pic in enumerate(pictures):
        desc = pic.desc
        while "APIC:" + desc in tags:
            desc += f" [{i+1}]"
        tags.add(APIC(encoding=1, mime=pic.mime, type=pic.type, desc=desc, data=pic.data))
    tags.save(output, v2_version=3)
    if lyrics and ID3(output).getall("USLT")[0].text != lyrics[0]:
        raise ValueError("Embedded lyrics did not survive conversion")


def convert(ffmpeg, src, dest, quality):
    dest.parent.mkdir(parents=True, exist_ok=True)
    if dest.exists():
        return "Already exists"
    with tempfile.TemporaryDirectory(dir=dest.parent) as tmp:
        output = Path(tmp) / "encoded.mp3"
        result = subprocess.run([
            ffmpeg, "-nostdin", "-hide_banner", "-loglevel", "error", "-xerror",
            "-i", str(src), "-map", "0:a:0", "-map_metadata", "-1",
            "-c:a", "libmp3lame", *quality, "-id3v2_version", "0",
            str(output),
        ], capture_output=True, encoding="utf-8", errors="replace",
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
        if result.returncode or not output.is_file() or not output.stat().st_size:
            raise ValueError(result.stderr.strip() or "Encoder produced no audio")
        copy_tags(src, output)
        # Publish only complete files and never replace an existing destination.
        if os.name == "nt":
            output.rename(dest)
        else:
            os.link(output, dest)
    return "Converted"


def batch(inputs, output, quality, log):
    ffmpeg = encoder()
    if not ffmpeg:
        raise ValueError("Install FFmpeg with libmp3lame and add it to PATH.")
    jobs = {}
    destinations = set()
    for path in inputs:
        path = Path(path).resolve()
        folder = path.is_dir()
        base = path if folder else path.parent
        root = Path(output).resolve() if output else base / "MP3"
        for src in sorted(path.rglob("*")) if folder else [path]:
            suffix = src.suffix.lower()
            if suffix not in (".flac", ".opus", ".ogg") or src in jobs or not src.is_file():
                continue
            if suffix == ".ogg":
                with src.open("rb") as stream:
                    if b"OpusHead" not in stream.read(64):
                        continue
            dest = root / src.relative_to(base).with_suffix(".mp3")
            if dest in destinations:
                candidate = dest.with_name(f"{src.name}.mp3")
                n = 2
                while candidate in destinations:
                    candidate = dest.with_name(f"{src.name} ({n}).mp3")
                    n += 1
                dest = candidate
            destinations.add(dest)
            jobs[src] = dest
    if not jobs:
        raise ValueError("No FLAC or Opus files found.")
    if any(src.suffix.lower() != ".flac" for src in jobs):
        log("Opus is already compressed. MP3 conversion can reduce quality and increase size.")
    done = failed = before = after = 0
    for index, (src, dest) in enumerate(jobs.items(), 1):
        log(f"{index}/{len(jobs)}   {src.name}")
        try:
            status = convert(ffmpeg, src, dest, quality)
            if status == "Converted":
                done += 1
                before += src.stat().st_size
                after += dest.stat().st_size
            log(f"{status}   {dest}")
        except (OSError, ValueError, MutagenError) as error:
            failed += 1
            log(f"Failed   {error}")
    log(f"Converted {done}   ·   Skipped {len(jobs)-done-failed}   ·   Failed {failed}")
    if before:
        log(f"{before / 1e6:.2f} MB → {after / 1e6:.2f} MB")
    return failed


def run_media(tool, *args):
    result = subprocess.run([tool, "-v", "error", *args], capture_output=True,
                            encoding="utf-8", errors="replace",
                            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
    if result.returncode:
        raise ValueError(result.stderr.strip() or "Media tool failed")
    return result.stdout


def audio_hash(ffmpeg, path, codec):
    digest = run_media(ffmpeg, "-nostdin", "-i", str(path), "-map", "0:a:0",
                       "-c:a", codec, "-f", "hash", "-hash", "sha256", "-").strip()
    if not re.fullmatch(r"SHA256=[0-9a-f]{64}", digest):
        raise ValueError("Could not verify audio")
    return digest


def trim_padding(path, samples):
    # WebM DiscardPadding sometimes gets lost during stream copy. In Ogg
    # the final granule position specifies the end in 48 kHz samples.
    with path.open("r+b") as stream:
        while True:
            offset = stream.tell()
            page = OggPage(stream)
            if page.last:
                page.position -= samples
                data = page.write()  # also recalculates the page checksum
                if len(data) != stream.tell() - offset:
                    raise ValueError("Unexpected Ogg page size")
                stream.seek(offset)
                stream.write(data)
                return


def repair_one(ffmpeg, probe, src, dest):
    with src.open("rb") as stream:
        magic = stream.read(4)
    if magic == b"OggS":
        OggOpus(src)
        return "Already Ogg Opus"
    if magic != b"\x1aE\xdf\xa3":
        raise ValueError("Unrecognized container")
    if dest.exists():
        return "Destination exists"
    info = json.loads(run_media(probe, "-show_streams", "-show_format", "-show_chapters",
                                "-of", "json", str(src)))
    streams = info["streams"]
    if len(streams) != 1 or streams[0].get("codec_name") != "opus" or info.get("chapters"):
        raise ValueError("Expected a single Opus track without chapters")
    dest.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=dest.parent) as tmp:
        out = Path(tmp) / "fixed.opus"
        run_media(ffmpeg, "-nostdin", "-i", str(src), "-map", "0:a:0",
                  "-c:a", "copy", "-map_metadata", "0", "-f", "ogg", str(out))
        audio = OggOpus(out)
        for section in (info["format"], streams[0]):
            for key, value in section.get("tags", {}).items():
                if key.lower() != "duration":
                    audio[key] = value
        audio.save()
        expected = audio_hash(ffmpeg, src, "pcm_f32le")
        if audio_hash(ffmpeg, out, "pcm_f32le") != expected:
            packets = run_media(probe, "-show_packets", "-show_entries",
                                "packet=:packet_side_data=discard_padding", "-of", "compact", str(src))
            padding = re.findall(r"discard_padding=(\d+)", packets)
            if padding and 0 < int(padding[-1]) <= 5760:
                trim_padding(out, int(padding[-1]))
            if audio_hash(ffmpeg, out, "pcm_f32le") != expected:
                raise ValueError("Decoded audio differs. No output saved.")
        if audio_hash(ffmpeg, src, "copy") != audio_hash(ffmpeg, out, "copy"):
            raise ValueError("Opus packets differ. No output saved.")
        OggOpus(out)
        if os.name == "nt":
            out.rename(dest)
        else:
            os.link(out, dest)
    return "Repaired"


def repair_batch(inputs, output, log):
    ffmpeg = encoder()
    if not ffmpeg:
        raise ValueError("FFmpeg is required for repair.")
    probe = Path(ffmpeg).with_name("ffprobe.exe" if os.name == "nt" else "ffprobe")
    if not probe.is_file():
        probe = shutil.which("ffprobe")
    if not probe:
        raise ValueError("FFprobe is required for repair.")
    jobs = {}
    for arg in inputs:
        path = Path(arg).resolve()
        base = path if path.is_dir() else path.parent
        root = Path(output).resolve() if output else base / "Repaired Opus"
        for src in sorted(path.rglob("*")) if path.is_dir() else [path]:
            if src.suffix.lower() == ".opus" and src.is_file() and "Repaired Opus" not in src.relative_to(base).parts:
                jobs[src] = root / src.relative_to(base)
    if not jobs:
        raise ValueError("No .opus files found.")
    fixed = failed = 0
    for i, (src, dest) in enumerate(jobs.items(), 1):
        log(f"{i}/{len(jobs)}   {src.name}")
        try:
            status = repair_one(ffmpeg, probe, src, dest)
            fixed += status == "Repaired"
            log(f"{status}   {dest if status == 'Repaired' else src}")
        except (OSError, ValueError, MutagenError, EOFError) as error:
            failed += 1
            log(f"Failed   {error}")
    log(f"Repaired {fixed}   Skipped {len(jobs)-fixed-failed}   Failed {failed}")
    return failed


def window():
    import tkinter as tk
    from tkinter import filedialog, ttk
    from tkinter.scrolledtext import ScrolledText

    root = tk.Tk()
    root.title("MP3 converter and Opus repair")
    root.minsize(570, 405)
    frame = ttk.Frame(root, padding=18)
    frame.pack(fill="both", expand=True)
    frame.columnconfigure(1, weight=1)
    frame.rowconfigure(5, weight=1)
    inputs = []
    selection = tk.StringVar(value="Choose tracks or an album folder")
    output = tk.StringVar()
    quality = tk.StringVar(value=next(iter(QUALITY)))
    messages = queue.Queue()

    def choose(folder):
        paths = [filedialog.askdirectory()] if folder else filedialog.askopenfilenames(
            filetypes=[("FLAC and Opus audio", "*.flac *.FLAC *.opus *.OPUS *.ogg *.OGG")])
        if paths and paths[0]:
            inputs[:] = paths
            selection.set(Path(paths[0]).name if len(paths) == 1 else f"{len(paths)} files")

    def run(repair=False):
        if not inputs:
            choose(False)
        if not inputs:
            return
        start.configure(state="disabled")
        fix.configure(state="disabled")
        text.delete("1.0", "end")
        args = (inputs.copy(), output.get().strip(), QUALITY[quality.get()])

        def worker():
            try:
                if repair:
                    repair_batch(args[0], args[1], messages.put)
                else:
                    batch(*args, messages.put)
            except Exception as error:
                messages.put(str(error))
            finally:
                messages.put(None)

        threading.Thread(target=worker).start()
        poll()

    def poll():
        while not messages.empty():
            message = messages.get_nowait()
            if message is None:
                start.configure(state="normal")
                fix.configure(state="normal")
                return
            text.insert("end", message + "\n")
            text.see("end")
        root.after(100, poll)

    ttk.Label(frame, text="MP3 converter and Opus repair", font=("Segoe UI", 18, "bold")).grid(
        row=0, columnspan=3, sticky="w", pady=(0, 12))
    ttk.Button(frame, text="Choose files", command=lambda: choose(False)).grid(row=1, column=0)
    ttk.Label(frame, textvariable=selection, width=28).grid(row=1, column=1, padx=10, sticky="ew")
    ttk.Button(frame, text="Choose folder", command=lambda: choose(True)).grid(row=1, column=2)
    ttk.Label(frame, text="Quality").grid(row=2, column=0, sticky="w")
    ttk.Combobox(frame, values=list(QUALITY), textvariable=quality, state="readonly").grid(
        row=2, column=1, columnspan=2, sticky="ew", padx=(10, 0), pady=12)
    ttk.Label(frame, text="Save to").grid(row=3, column=0, sticky="w")
    ttk.Entry(frame, textvariable=output).grid(row=3, column=1, padx=10, sticky="ew")
    ttk.Button(frame, text="Browse", command=lambda: output.set(
        filedialog.askdirectory() or output.get())).grid(row=3, column=2, sticky="ew")
    ttk.Label(frame, text="Blank saves to MP3 or Repaired Opus subfolders. Originals stay intact.\nRepair copies WebM audio into Ogg Opus without changing quality.").grid(
        row=4, columnspan=3, sticky="w", pady=10)
    text = ScrolledText(frame, width=62, height=9, wrap="word")
    text.grid(row=5, columnspan=3, sticky="nsew")
    start = ttk.Button(frame, text="Convert to MP3", command=run)
    start.grid(row=6, column=0, sticky="ew", pady=(14, 0))
    fix = ttk.Button(frame, text="Repair Opus files", command=lambda: run(True))
    fix.grid(row=6, column=1, columnspan=2, sticky="ew", padx=(12, 0), pady=(14, 0))
    root.mainloop()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", nargs="*")
    parser.add_argument("-o", "--output")
    parser.add_argument("-q", "--quality", choices=["V0", "V2", "320"], default="V0")
    parser.add_argument("--repair-opus", action="store_true", help="Save verified Ogg Opus copies of WebM .opus files")
    options = parser.parse_args()
    if options.inputs:
        if sys.stdout:
            sys.stdout.reconfigure(errors="replace")
        preset = list(QUALITY.values())[["V0", "V2", "320"].index(options.quality)]
        try:
            failures = (repair_batch(options.inputs, options.output, print) if options.repair_opus
                        else batch(options.inputs, options.output, preset, print))
            raise SystemExit(int(bool(failures)))
        except (OSError, ValueError, MutagenError) as exc:
            parser.error(str(exc))
    else:
        window()
