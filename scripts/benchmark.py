"""Run the compiler and course MARS for a SysY program or a directory of fixtures."""

import argparse
import json
from pathlib import Path
import re
import shutil
import subprocess
import tarfile
import tempfile

ROOT = Path(__file__).resolve().parent.parent
MARS = ROOT / "lib" / "mars-2026-BUAA.jar"
WORK = ROOT / "forTest" / "benchmark"
PASSES = {
    "reassoc": "optim.reassoc",
    "sccp": "optim.sccp",
    "immediates": "optim.mips.immediates",
    "layout": "optim.mips.layout",
    "bool-compare": "optim.boolCompare",
    "counted-loops": "optim.countedLoops",
    "symbolic-counted-loops": "optim.symbolicCountedLoops",
    "global-to-local": "optim.globalToLocal",
    "object-memory": "optim.objectMemory",
    "same-phi-cfg": "optim.samePhiCFG",
}
O0 = ["-Doptim.ir=false", "-Doptim.mips.gen=false", "-Doptim.mips=false"]
COUNTERS = ("Divide", "Multiply", "Jump", "Branch", "Memory", "Other")


def command(args, directory, log, *, input_data=None, output=None):
    try:
        result = subprocess.run(args, cwd=directory, input=input_data, capture_output=True, timeout=120)
    except subprocess.TimeoutExpired as exc:
        (directory / log).write_bytes((exc.stderr or b"") + b"\nProcess timed out after 120 seconds\n")
        if output:
            (directory / output).write_bytes(exc.stdout or b"")
        raise RuntimeError(f"{Path(args[0]).name} timed out; see {log}") from exc

    (directory / log).write_bytes(result.stderr if output else result.stdout + result.stderr)
    if output:
        (directory / output).write_bytes(result.stdout)
    if result.returncode:
        tail = result.stderr.decode("utf-8", errors="replace").strip().splitlines()
        detail = tail[0] if tail else log
        raise RuntimeError(f"{Path(args[0]).name} exited {result.returncode}: {detail}")
    return result.stdout


def compile_java(src, directory, mode):
    classes = directory / mode
    classes.mkdir()
    command(["javac", "--release", "17", "-encoding", "UTF-8", "-d", str(classes),
             *map(str, sorted(src.rglob("*.java")))], directory, f"{mode}-javac.log")
    return classes


def baseline_source(revision, directory):
    pinned = command(["git", "rev-parse", "--verify", "--end-of-options", revision + "^{commit}"],
                     ROOT, str(directory / "git-baseline.log")).decode().strip()
    archive_path = directory / "baseline.tar"
    command(["git", "archive", pinned, "src"], ROOT, str(directory / "git-archive.log"),
            output=str(archive_path))
    with tarfile.open(archive_path) as archive:
        # Git trees can contain symlinks. Only ordinary Java sources are required for javac.
        for item in archive:
            path = Path(item.name)
            if (item.isfile() and not path.is_absolute() and path.parts[0] == "src"
                    and ".." not in path.parts and path.suffix == ".java"):
                dest = directory / "baseline" / path
                dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_bytes(archive.extractfile(item).read())
    print(f"Baseline {pinned}")
    return directory / "baseline" / "src"


def run_mode(case, mode, classes, flags, data):
    directory = case / mode
    directory.mkdir()
    shutil.copyfile(case / "testfile.txt", directory / "testfile.txt")
    (directory / "options.json").write_text(json.dumps(flags), encoding="utf-8")
    command(["java", *flags, "-cp", str(classes), "Compiler"], directory, "compiler.log")
    if not (directory / "mips.txt").is_file():
        error = directory / "error.txt"
        detail = error.read_text(encoding="utf-8").strip() if error.exists() else ""
        raise RuntimeError(f"Compiler did not generate mips.txt{(' (' + detail + ')') if detail else ''}")
    stdout = command(["java", "-jar", str(MARS), "--no-copyright", "--messages-to-stderr",
                      "--assemble-error-exit-code=1", "--simulate-error-exit-code=2",
                      "--instruction-statistics=statistics.json", "mips.txt"],
                     directory, "mars.log", input_data=data, output="output.txt")
    stats = json.loads((directory / "statistics.json").read_text(encoding="utf-8"))
    return stdout, stats


def fixture_paths(paths, input_path, expected_path):
    for path in paths:
        path = path.resolve()
        if path.is_dir():
            yield from ((source, None, None, True) for source in sorted(path.rglob("testfile*.txt")))
        else:
            yield path, input_path, expected_path, len(paths) > 1


def resolve_fixture(source, input_path, expected_path, find_sidecars):
    if not source.is_file():
        raise ValueError(f"Missing source file: {source}")
    source_data = source.read_bytes()
    if not source_data.strip():
        raise ValueError(f"Missing or empty source file: {source}")
    match = re.fullmatch(r"testfile(.*)", source.stem)
    if find_sidecars and match:
        index = match[1]
        sibling_input = source.with_name(f"input{index}.txt")
        sibling_expected = source.with_name(f"output{index}.txt")
        if input_path is None and sibling_input.is_file():
            input_path = sibling_input
        if expected_path is None and sibling_expected.is_file():
            expected_path = sibling_expected
    return source, source_data, input_path.read_bytes() if input_path else b"", (
        expected_path.read_bytes() if expected_path else None
    )


def check_case(case, fixture, modes, allow_missing_newline):
    source, source_data, data, expected = fixture
    case.mkdir()
    (case / "source.txt").write_text(str(source) + "\n", encoding="utf-8")
    (case / "testfile.txt").write_bytes(source_data)
    (case / "input.txt").write_bytes(data)
    if expected is not None:
        (case / "expected.txt").write_bytes(expected)

    out = {}
    errors = []
    for name, (classes, flags) in modes.items():
        try:
            out[name] = run_mode(case, name, classes, flags, data)
        except (ValueError, OSError, RuntimeError) as error:
            errors.append(f"{name}: {error}")

    for name, (stdout, _) in out.items():
        if name != "O0" and "O0" in out and stdout != out["O0"][0]:
            errors.append(f"{name}: output differs from O0")
        expected_match = expected is None or stdout == expected
        if allow_missing_newline and expected is not None and not expected.endswith(b"\n"):
            expected_match |= stdout == expected + b"\n"
        if not expected_match:
            errors.append(f"{name}: output differs from expected")
    if errors:
        (case / "failure.txt").write_text("\n".join(errors) + "\n", encoding="utf-8")
    return out, errors


def print_results(name, results, widths, verbose):
    print(f"{name:<38}", end="")
    for mode, width in widths.items():
        if mode in results:
            print(f"{results[mode][1]['finalCycles']:>{width},.1f}", end="")
        else:
            print(f"{'-':>{width}}", end="")
    print()
    if verbose:
        categories = {key: [stats["items"][key]["instructionCount"] for _, stats in results.values()]
                      for key in COUNTERS}
        for key, counts in categories.items():
            print(f"  {key:<14} " + " ".join(f"{name}={count}" for name, count in zip(results, counts)))
        if "O2" in results:
            print(results["O2"][0].decode("utf-8", errors="replace"), end="")


def parse_args():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("sources", type=Path, nargs="+", help="SysY files or fixture directories")
    parser.add_argument("--input", type=Path, help="Single-case input")
    parser.add_argument("--expected", type=Path, help="Single-case expected stdout")
    parser.add_argument("--save", action="store_true", help="Preserve every run under forTest/benchmark")
    parser.add_argument("--disable", choices=PASSES, action="append", default=[], help="Turn off a pass in O2")
    parser.add_argument("--ablate", action="store_true", help="Run O2 with each new pass independently disabled")
    parser.add_argument("--baseline", metavar="REV", help="Compare against a Git commit using an isolated archive")
    parser.add_argument("--v7", dest="baseline", action="store_const", const="b08603a", help="Use V7 as baseline")
    parser.add_argument("--allow-missing-expected-newline", action="store_true",
                        help="Accept exactly one terminal LF missing from the expected file only")
    parser.add_argument("--verbose", action="store_true", help="Print MARS counters and O2 program output")
    args = parser.parse_args()
    if (args.input or args.expected) and (len(args.sources) != 1 or args.sources[0].is_dir()):
        parser.error("--input and --expected require a single source file")

    try:
        fixtures = [resolve_fixture(*case) for case in fixture_paths(args.sources, args.input, args.expected)]
        if not fixtures:
            parser.error("No SysY fixtures found")
    except (ValueError, OSError) as error:
        parser.error(str(error))
    return args, fixtures


def main():
    args, fixtures = parse_args()
    failed = False
    with tempfile.TemporaryDirectory(prefix="izawami-benchmark-") as temp:
        run = Path(temp)
        try:
            classes = compile_java(ROOT / "src", run, "current-classes")
            o2 = [f"-D{PASSES[name]}=false" for name in dict.fromkeys(args.disable)]
            modes = {"O0": (classes, O0), "O2": (classes, o2)}
            if args.ablate:
                for name, prop in PASSES.items():
                    if name not in args.disable:
                        modes["no-" + name] = (classes, o2 + [f"-D{prop}=false"])
            if args.baseline:
                src = baseline_source(args.baseline, run)
                modes["Baseline"] = (compile_java(src, run, "baseline-classes"), [])

            widths = {name: max(14, len(name) + 2) for name in modes}
            print(f"{'Case / Final Cycles':<38}" + "".join(f"{name:>{width}}" for name, width in widths.items()))
            totals = dict.fromkeys(modes, 0.0)
            passed = 0
            summary = []
            for i, fixture in enumerate(fixtures, 1):
                source = fixture[0]
                label = str(source.relative_to(ROOT) if source.is_relative_to(ROOT) else source)
                if len(label) > 36 and source.name == "testfile.txt":
                    label = source.parent.name
                directory = run / f"{i:03}-{source.parent.name}-{source.stem}"
                result, errors = check_case(directory, fixture, modes, args.allow_missing_expected_newline)
                print_results(label, result, widths, args.verbose or len(fixtures) == 1)
                summary.append({"source": str(source), "directory": directory.name, "errors": errors,
                                "statistics": {name: stats for name, (_, stats) in result.items()}})
                if errors:
                    failed = True
                    for error in errors:
                        print(f"  FAIL {error}")
                else:
                    passed += 1
                    for name, (_, stats) in result.items():
                        totals[name] += stats["finalCycles"]
            if len(fixtures) > 1 and passed:
                print(f"{f'Total across {passed} passing cases':<38}"
                      + "".join(f"{totals[name]:>{width},.1f}" for name, width in widths.items()))
            expected_count = sum(expected is not None for _, _, _, expected in fixtures)
            print(f"{passed}/{len(fixtures)} passed ({expected_count} with independent expected output)")
            for baseline in ("O0", "Baseline"):
                if totals.get(baseline, 0):
                    reduction = (1 - totals["O2"] / totals[baseline]) * 100
                    print(f"O2 cycle reduction vs {baseline}: {reduction:.2f}%")
            (run / "summary.json").write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
        except (ValueError, OSError, RuntimeError) as error:
            failed = True
            print(f"FAIL {error}")
        if args.save or failed:
            WORK.mkdir(parents=True, exist_ok=True)
            saved = Path(tempfile.mkdtemp(prefix="run-", dir=WORK))
            # Preserve sources, IR, assembly, outputs, statistics and logs. Class files are reproducible.
            shutil.copytree(run, saved, dirs_exist_ok=True,
                            ignore=shutil.ignore_patterns("*-classes", "baseline", "baseline.tar"))
            print(f"Artifacts saved to {saved}")
    return int(failed)


if __name__ == "__main__":
    raise SystemExit(main())
