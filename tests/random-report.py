#!/usr/bin/env python3
"""Runs the cases of tests/random and reports the values drawn and the run time.

Usage: random-report.py --cmd <cmd> --out <dir> [--solvers <name>...] [--seeds <n>...]
           [--timeout <seconds>] [--cases <case>...]

<cmd> is the command that starts PSSGen, as PSSGEN of run-tests.sh. A case is a
directory of tests/random that holds draw.pss; --cases names the cases to run, by
default all of them. Each case runs once per solver and seed, in <out>/<case>/<solver>/,
as "draw.pss -o seed_<n>.s -root pss_top::root_a -seed <n> -solver <solver>"; stdout
and stderr go to seed_<n>.log. The case directories are never written.

The output of a case is read line by line:
  # <text>            describes the case
  # <name>: <text>    describes the value <name>
  <name>=<value>      one sample of <name>; a line may hold several, split at white space
  <name>+=<value>     appends <value> to the open sample of <name>, a sequence
  <name>=             ends the open sample of <name>
Every other line is skipped. The samples of the seeds of one solver are added up.

<out>/report.md holds the run time of every case and solver and, for every value, the
number of samples per value drawn, or per range of values when there are more than
VALUE_ROWS different ones, next to the share an even draw would give. A case has no
expected result: a run that fails or exceeds the timeout is a line of the report.

The exit status is 0 when the report was written and 2 on a usage error.
"""

import argparse
import os
import re
import resource
import shlex
import subprocess
import sys
import threading
import time

CASES_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "random")
MODEL = "draw.pss"
ROOT = "pss_top::root_a"

VALUE_ROWS = 32     # at most this many different values get a row each
RANGES = 10         # number of ranges that the values are grouped into otherwise
BAR = 20            # width of the bar of the largest share

TOKEN = re.compile(r"(\S+?)(\+=|=)(\S*)")
LEGEND = re.compile(r"#\s*(\S+):\s+(.*)")
INTEGER = re.compile(r"-?\d+\Z")


def die(text):
    print("random-report.py: " + text, file=sys.stderr)
    sys.exit(2)


def list_cases():
    return sorted(d for d in os.listdir(CASES_DIR)
                  if os.path.isfile(os.path.join(CASES_DIR, d, MODEL)))


class Run:
    """One PSSGen run of a case."""

    def __init__(self):
        self.status = ""        # "ok", "exit <n>" or "timeout"
        self.wall = 0.0
        self.cpu = 0.0
        self.lines = 0          # output lines that hold a sample
        self.message = ""       # last line of the log of a run that is not ok


class Result:
    """The runs of one case with one solver and the samples they gave."""

    def __init__(self):
        self.runs = []
        self.samples = {}       # name -> list of values, in output order
        self.about = []         # texts that describe the case
        self.legend = {}        # name -> text


def run_case(cmd, case, solver, seed, out_dir, timeout):
    model = os.path.join(CASES_DIR, case, MODEL)
    out, log = "seed_%s.s" % seed, "seed_%s.log" % seed
    for name in (out, log):
        if os.path.exists(os.path.join(out_dir, name)):
            os.remove(os.path.join(out_dir, name))
    args = cmd + [model, "-o", out, "-root", ROOT, "-seed", str(seed), "-solver", solver]
    run = Run()
    before = resource.getrusage(resource.RUSAGE_CHILDREN)
    start = time.perf_counter()
    with open(os.path.join(out_dir, log), "w") as log_file:
        try:
            process = subprocess.Popen(args, cwd=out_dir, stdout=log_file,
                                       stderr=subprocess.STDOUT)
        except OSError as error:
            die("cannot run '%s': %s" % (args[0], error))
        # A wait with a timeout polls; the timer leaves the wait, and so the time, exact.
        timer = threading.Timer(timeout, process.kill)
        timer.start()
        rc = process.wait()
        run.wall = time.perf_counter() - start
        expired = not timer.is_alive()
        timer.cancel()
    if expired and rc != 0:
        run.status = "timeout"
    else:
        run.status = "ok" if rc == 0 else "exit %d" % rc
    after = resource.getrusage(resource.RUSAGE_CHILDREN)
    run.cpu = (after.ru_utime - before.ru_utime) + (after.ru_stime - before.ru_stime)
    if run.status != "ok":
        with open(os.path.join(out_dir, log), errors="replace") as log_file:
            lines = [line.strip() for line in log_file if line.strip()]
        run.message = lines[-1] if lines else ""
    return run, os.path.join(out_dir, out)


def read_output(path, result):
    """Adds the samples of one output file to result; returns the lines with a sample."""
    notes, open_samples, sample_lines = [], {}, 0
    with open(path, errors="replace") as output:
        for line in output:
            line = line.strip()
            if line.startswith("#"):
                notes.append(line)
                continue
            tokens = TOKEN.findall(line)
            if tokens:
                sample_lines += 1
            for name, operator, value in tokens:
                if operator == "+=":
                    open_samples.setdefault(name, []).append(value)
                elif value:
                    result.samples.setdefault(name, []).append(value)
                elif name in open_samples:
                    result.samples.setdefault(name, []).append(",".join(open_samples.pop(name)))
    for note in notes:
        match = LEGEND.match(note)
        if match and match.group(1) in result.samples:
            result.legend[match.group(1)] = match.group(2)
        else:
            text = note.lstrip("#").strip()
            if text and text not in result.about:
                result.about.append(text)
    return sample_lines


def number(value):
    """A mean or a wide integer in at most 7 significant digits."""
    if isinstance(value, int) and abs(value) < 10 ** 7:
        return str(value)
    return "%.6g" % value


def chi_square(counts, expected):
    return sum((c - e) ** 2 / e for c, e in zip(counts, expected) if e > 0)


class Rows:
    """The rows of one value: a label, the share of an even draw, a count per solver."""

    def __init__(self, samples_by_solver):
        """samples_by_solver: solver -> list of values, for the solvers that gave some."""
        self.solvers = list(samples_by_solver)
        values = set()
        for samples in samples_by_solver.values():
            values.update(samples)
        self.numeric = all(INTEGER.match(v) for v in values)
        self.summary = {}
        if self.numeric:
            by_solver = {s: [int(v) for v in samples_by_solver[s]] for s in self.solvers}
            keys = sorted(int(v) for v in values)
        else:
            by_solver = samples_by_solver
            keys = sorted(values)
        if self.numeric and len(keys) > VALUE_ROWS:
            self.ranged = True
            low, high = keys[0], keys[-1]
            width = -(-(high - low + 1) // RANGES)
            bounds = [(a, min(a + width - 1, high)) for a in range(low, high + 1, width)]
            self.labels = ["%s .. %s" % (number(a), number(b)) for a, b in bounds]
            self.even = [(b - a + 1) / (high - low + 1) for a, b in bounds]
            index = lambda v: (v - low) // width
        else:
            self.ranged = False
            self.labels = [str(k) for k in keys]
            self.even = [1 / len(keys)] * len(keys)
            position = {k: i for i, k in enumerate(keys)}
            index = lambda v: position[v]
        self.counts = {}
        for solver in self.solvers:
            counts = [0] * len(self.labels)
            for v in by_solver[solver]:
                counts[index(v)] += 1
            self.counts[solver] = counts
            self.summary[solver] = self.summarize(by_solver[solver], counts)

    def summarize(self, samples, counts):
        total = len(samples)
        different = len(set(samples))
        text = "%d samples, %d different value%s" % (total, different,
                                                     "" if different == 1 else "s")
        if self.numeric:
            text += ", min %s, max %s, mean %s" % (number(min(samples)), number(max(samples)),
                                                    number(sum(samples) / total))
        if len(counts) > 1:
            chi = chi_square(counts, [e * total for e in self.even])
            text += ", chi-square %.1f on %d degrees of freedom" % (chi, len(counts) - 1)
        return text

    def table(self):
        width = max(len(label) for label in self.labels + ["range" if self.ranged else "value"])
        head = "%-*s  %6s" % (width, "range" if self.ranged else "value", "even")
        for solver in self.solvers:
            head += "  | %-*s" % (16 + BAR, solver + ": count, share")
        lines = [head.rstrip()]
        largest = {s: max(self.counts[s]) or 1 for s in self.solvers}
        total = {s: sum(self.counts[s]) or 1 for s in self.solvers}
        for i, label in enumerate(self.labels):
            line = "%-*s  %5.1f%%" % (width, label, 100 * self.even[i])
            for solver in self.solvers:
                count = self.counts[solver][i]
                bar = "#" * int(round(BAR * count / largest[solver]))
                line += "  | %6d %6.2f%% %-*s" % (count, 100 * count / total[solver], BAR, bar)
            lines.append(line.rstrip())
        return lines


def mean(values):
    return sum(values) / len(values) if values else 0.0


def status_of(runs):
    bad = [run for run in runs if run.status != "ok"]
    if not bad:
        return "ok"
    text = bad[0].status
    if len(bad) < len(runs):
        text += " (%d of %d runs)" % (len(bad), len(runs))
    return text


def write_report(path, args, cases, results):
    out = ["# PSSGen random report", "",
           "- Command: `%s`" % " ".join(args.cmd),
           "- Solvers: %s" % ", ".join(args.solvers),
           "- Seeds: %s" % ", ".join(str(s) for s in args.seeds),
           "- Written: %s" % time.strftime("%Y-%m-%d %H:%M:%S"),
           "",
           "## Run time", "",
           "One PSSGen run per seed; the times are the mean of the runs and include the",
           "start of PSSGen and the parsing of the case. A line is an output line with at",
           "least one sample.", "",
           "| Case | Solver | Runs | Lines | Wall s | CPU s | Wall ms/line | Status |",
           "|---|---|---:|---:|---:|---:|---:|---|"]
    for case in cases:
        for solver in args.solvers:
            runs = results[case][solver].runs
            lines = mean([run.lines for run in runs])
            wall = mean([run.wall for run in runs])
            per_line = "%.3f" % (1000 * wall / lines) if lines else "-"
            out.append("| %s | %s | %d | %d | %.2f | %.2f | %s | %s |" % (
                case, solver, len(runs), round(lines), wall,
                mean([run.cpu for run in runs]), per_line, status_of(runs)))
    out += ["", "## Distribution", "",
            "`even` is the share of a row when the values drawn are all equally likely;",
            "for a row that is a range, the values are all the integers from the smallest",
            "to the largest value drawn. Chi-square compares the counts with that even",
            "draw; for an even draw it is near the degrees of freedom.", ""]
    for case in cases:
        out += ["### %s" % case, ""]
        by_solver = results[case]
        about = []
        for solver in args.solvers:
            about += [text for text in by_solver[solver].about if text not in about]
        out += about
        for solver in args.solvers:
            for run in by_solver[solver].runs:
                if run.status != "ok":
                    message = ": `%s`" % run.message if run.message else ""
                    out += ["", "- %s: %s%s" % (solver, run.status, message)]
        names = []
        for solver in args.solvers:
            names += [n for n in by_solver[solver].samples if n not in names]
        for name in names:
            legend = ""
            for solver in args.solvers:
                legend = legend or by_solver[solver].legend.get(name, "")
            out += ["", "#### %s" % name, ""]
            if legend:
                out += [legend, ""]
            rows = Rows({s: by_solver[s].samples[name] for s in args.solvers
                         if name in by_solver[s].samples})
            for solver in rows.solvers:
                out.append("- %s: %s" % (solver, rows.summary[solver]))
            out += ["", "```"] + rows.table() + ["```"]
        out.append("")
    with open(path, "w") as report:
        report.write("\n".join(out).rstrip() + "\n")


def main():
    parser = argparse.ArgumentParser(description="Report the values drawn and the run time "
                                                 "of the cases of tests/random.")
    parser.add_argument("--cmd", required=True, help="command that starts PSSGen")
    parser.add_argument("--out", required=True, help="directory of the outputs and report.md")
    parser.add_argument("--solvers", nargs="+", default=["uniform", "retry", "propagate"])
    parser.add_argument("--seeds", nargs="+", type=int, default=[1234])
    parser.add_argument("--timeout", type=float, default=300, help="seconds per run")
    parser.add_argument("--cases", nargs="*", default=[], help="cases to run; default: all")
    args = parser.parse_args()
    args.cmd = shlex.split(args.cmd)
    if not args.cmd:
        die("--cmd is empty")
    cases = args.cases or list_cases()
    for case in cases:
        if not os.path.isfile(os.path.join(CASES_DIR, case, MODEL)):
            die("no such case: %s (no %s)" % (case, os.path.join(CASES_DIR, case, MODEL)))
    out = os.path.abspath(args.out)

    results = {}
    for case in cases:
        results[case] = {}
        for solver in args.solvers:
            result = results[case][solver] = Result()
            out_dir = os.path.join(out, case, solver)
            os.makedirs(out_dir, exist_ok=True)
            for seed in args.seeds:
                run, output = run_case(args.cmd, case, solver, seed, out_dir, args.timeout)
                if os.path.isfile(output):
                    run.lines = read_output(output, result)
                result.runs.append(run)
                print("%-16s %-10s seed %-6s %7.2f s  %6d lines  %s" % (
                    case, solver, seed, run.wall, run.lines, run.status), flush=True)
    report = os.path.join(out, "report.md")
    write_report(report, args, cases, results)
    print("Report: " + report)


if __name__ == "__main__":
    main()
