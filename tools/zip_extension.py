"""Zips the Brave extension for a release page: every file of extension/ that the browser needs, and no tests."""
import pathlib
import sys
import zipfile

SOURCE = pathlib.Path(__file__).resolve().parent.parent / "extension"
LEFT_OUT = {"package.json"}


def main(out: str) -> None:
    files = sorted(p for p in SOURCE.iterdir() if p.is_file() and p.name not in LEFT_OUT and not p.name.startswith("."))
    if not any(p.name == "manifest.json" for p in files):
        sys.exit("extension/manifest.json is missing")
    pathlib.Path(out).parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        for p in files:
            z.write(p, p.name)
    print(f"{out}: {', '.join(p.name for p in files)}")


if __name__ == "__main__":
    main(sys.argv[1])
