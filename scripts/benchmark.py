'''
USAGE: python scripts/benchmark.py testfile.txt [--input input.txt] [--save]
'''

import argparse
import json
import shutil
import subprocess
import tempfile
from pathlib import Path
from contextlib import nullcontext


ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src"
MARS = ROOT / "lib" / "mars-2026-BUAA.jar"
WORK = ROOT / "forTest" / "benchmark"

MODES = {
    "O0": [
        "-Doptim.ir=false",
        "-Doptim.mips.gen=false",
        "-Doptim.mips=false",
    ],
    "O2": [
        "-Doptim.ir=true",
        "-Doptim.mips.gen=true",
        "-Doptim.mips=true",
    ],
}


def compile_java(build_dir):
    sources = sorted(SRC.rglob("*.java"))

    subprocess.run(
        [
            "javac",
            "--release", "17",
            "-encoding", "UTF-8",
            "-d", str(build_dir),
            *map(str, sources),
        ],
        check=True,
    )


def run_mode(mode, source, input_data, run_dir, build_dir):
    work_dir = run_dir / mode
    work_dir.mkdir()

    # 准备编译器输入
    shutil.copyfile(source, work_dir / "testfile.txt")

    # 运行编译器
    subprocess.run(
        [
            "java",
            *MODES[mode],
            "-cp", str(build_dir),
            "Compiler",
        ],
        cwd=work_dir,
        check=True,
        timeout=120,
    )

    if not (work_dir / "mips.txt").exists():
        raise RuntimeError(f"{mode}: mips.txt not generated")

    # 运行生成的 MIPS 汇编
    result = subprocess.run(
        [
            "java",
            "-jar", str(MARS),
            "--no-copyright",
            "--messages-to-stderr",
            "--assemble-error-exit-code=1",
            "--simulate-error-exit-code=2",
            "--instruction-statistics=statistics.json",
            "mips.txt",
        ],
        cwd=work_dir,
        input=input_data,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        check=True,
        timeout=120,
    )

    # 保存程序输出
    (work_dir / "output.txt").write_bytes(result.stdout)
    (work_dir / "mars.log").write_bytes(result.stderr)

    # 读取指令统计
    statistics = json.loads(
        (work_dir / "statistics.json").read_text(
            encoding="utf-8"
        )
    )

    return result.stdout, statistics


def print_statistics(o0, o2):
    print()
    print("=========== Efficiency Statistics ============")
    print(f"{'Category':<16}{'O0':>15}{'O2':>15}")
    print("-" * 46)

    categories = [
        "Divide",
        "Multiply",
        "Jump",
        "Branch",
        "Memory",
        "Other",
    ]

    for category in categories:
        before = o0["items"][category]["instructionCount"]
        after = o2["items"][category]["instructionCount"]

        print(f"{category:<16}{before:>15,}{after:>15,}")

    print("-" * 46)

    before = o0["totalInstructionCount"]
    after = o2["totalInstructionCount"]
    print(f"{'Instructions':<16}{before:>15,}{after:>15,}")

    before = o0["finalCycles"]
    after = o2["finalCycles"]
    print(f"{'FinalCycles':<16}{before:>15,.1f}{after:>15,.1f}")

    if before > 0:
        reduction = (1 - after / before) * 100
        print(f"\nReduction: {reduction:.2f}%")

    if after > 0:
        print(f"Speedup:   {before / after:.3f}x")



def main():
    parser = argparse.ArgumentParser()

    parser.add_argument("source", type=Path)
    parser.add_argument("--input", type=Path)
    parser.add_argument("--expected", type=Path)
    parser.add_argument(
        "--save",
        action="store_true",
        help="Keep benchmark results in forTest/benchmark/"
    )

    args = parser.parse_args()

    source = args.source.resolve()

    if not source.is_file():
        parser.error(f"Source file not found: {source}")

    if not source.read_text(encoding="utf-8").strip():
        parser.error(f"Source file is empty: {source}")

    input_data = (
        args.input.read_bytes()
        if args.input else b""
    )

    # 选择工作目录模式
    if args.save:
        WORK.mkdir(parents=True, exist_ok=True)
        context = nullcontext(
            tempfile.mkdtemp(prefix="run-", dir=WORK)
        )
    else:
        context = tempfile.TemporaryDirectory(
            prefix="izawami-benchmark-"
        )

    with context as directory:
        run_dir = Path(directory)

        build_dir = run_dir / "classes"
        build_dir.mkdir()

        print(f"Working directory: {run_dir}")

        print("Compiling Java...")
        compile_java(build_dir)

        print("Running O0...")
        output_o0, stats_o0 = run_mode(
            "O0", source, input_data, run_dir, build_dir
        )

        print("Running O2...")
        output_o2, stats_o2 = run_mode(
            "O2", source, input_data, run_dir, build_dir
        )

        # 差分测试
        # 显示程序输出
        print("\n========== Program Output ==========")

        print("[O0]")
        print(output_o0.decode("utf-8", errors="replace"))

        print("[O2]")
        print(output_o2.decode("utf-8", errors="replace"))

        # 差分测试
        if output_o0 != output_o2:
            print("FAIL: O0 and O2 outputs differ.")
            raise SystemExit(1)

        print("PASS: O0 and O2 outputs match.")

        # 与预期输出比较
        if args.expected:
            expected = args.expected.read_bytes()

            if output_o0 != expected:
                print("FAIL: output differs from expected.")
                raise SystemExit(1)

            print("PASS: output matches expected.")
        else:
            print("NOTE: no independent expected output supplied.")

        print_statistics(stats_o0, stats_o2)

        if args.save:
            print(f"\nResults saved to: {run_dir}")

    if not args.save:
        print("\nTemporary files cleaned up.")

if __name__ == "__main__":
    main()
