package pssgen.model;

import pssgen.inst.PSSFunctionInst;
import pssgen.inst.PSSInst;
import pssgen.proc.PSSExecBlock;
import pssgen.util.PSSRun;

/**
 * A {@code PSSPlatformQualifier} can be either {@code target} or {@code solve}.
 * According to PSS 3.1 Section 20.2.1.3, "Functions restricted to the solve
 * platform shall not be called directly or indirectly from target execs, namely
 * body, run_start, and run_end. Similarly, functions restricted to the target
 * platform shall not be called from solve execs, namely init_down, init_up,
 * pre_solve, post_solve, and pre_body." PSSExecKind has no pre_body: an exec
 * pre_body is reported as not supported.
 */
public enum PSSPlatformQualifier {

    /** the target platform */
    target,

    /** the solve platform */
    solve;

    /**
     * Returns {@code true} if a function restricted to this platform may be called, directly
     * or through other functions, from an exec block of a specified kind (PSS 3.1 Section
     * 20.2.1.3): a solve function from any exec but body, run_start and run_end, a target
     * function from any exec but the solve execs.
     *
     * @param k an exec kind
     * @return {@code true} if a function of this platform may be called in an exec of kind {@code k}
     */
    public boolean isAvailable(PSSExecKind k) {
        switch (this) {
        case target:
            return !isSolveExec(k);
        case solve:
            return !PSSExecKind.body.equals(k) && !PSSExecKind.run_start.equals(k) && !PSSExecKind.run_end.equals(k);
        default:
            throw new IllegalArgumentException("Unimplemented platform qualifier " + this);
        }
    }

    /**
     * Returns {@code true} for a solve exec kind: init_down, init_up, pre_solve and
     * post_solve (PSS 3.1 Section 20.2.1.3; pre_body is reported as not supported).
     *
     * @param k an exec kind
     * @return {@code true} if {@code k} is a solve exec kind
     */
    public static boolean isSolveExec(PSSExecKind k) {
        return PSSExecKind.init_down.equals(k) || PSSExecKind.init_up.equals(k)
                || PSSExecKind.pre_solve.equals(k) || PSSExecKind.post_solve.equals(k);
    }

    /**
     * Returns {@code true} for a target exec kind: body, run_start, run_end, header and
     * declaration (PSS 3.1 Section 20.1.2).
     *
     * @param k an exec kind
     * @return {@code true} if {@code k} is a target exec kind
     */
    public static boolean isTargetExec(PSSExecKind k) {
        return PSSExecKind.body.equals(k) || PSSExecKind.run_start.equals(k) || PSSExecKind.run_end.equals(k)
                || PSSExecKind.header.equals(k) || PSSExecKind.declaration.equals(k);
    }

    /**
     * Returns {@code true} if a specified instance is evaluated, directly or through
     * function calls, in a target exec block: a procedural one, found on the chain of
     * the exec block and the function calls from inst outward, or a target template,
     * whose mustaches the run evaluates.
     *
     * @param inst an instance
     * @return {@code true} if {@code inst} is evaluated in a target exec block
     */
    public static boolean inTargetExec(PSSInst inst) {
        PSSRun run = inst.runOrNull();
        if (run != null && run.inTargetTemplate())
            return true;
        for (; inst != null; inst = inst.getParent()) {
            PSSModel m = inst.getTypeModel();
            if (m instanceof PSSExecBlock && isTargetExec(((PSSExecBlock) m).getKind()))
                return true;
            if (inst instanceof PSSFunctionInst && isTargetExec(((PSSFunctionInst) inst).getExecKind()))
                return true;
        }
        return false;
    }

}