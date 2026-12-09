package pssgen.model;

import static org.junit.jupiter.api.Assertions.*;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * PSS 3.1 Section 20.2.1.3: a solve function shall not be called from the target execs
 * body, run_start and run_end, a target function not from the solve execs init_down,
 * init_up, pre_solve and post_solve. Procedural body, run_start and run_end execs are not
 * supported, so no model reaches the solve case; it is checked here.
 */
class PSSPlatformQualifierTest {

	private static final Set<PSSExecKind> SOLVE_EXECS = EnumSet.of(PSSExecKind.init_down, PSSExecKind.init_up,
			PSSExecKind.pre_solve, PSSExecKind.post_solve);

	private static final Set<PSSExecKind> NO_SOLVE_FUNCTION = EnumSet.of(PSSExecKind.body, PSSExecKind.run_start,
			PSSExecKind.run_end);

	@Test
	void targetFunctionIsNotAvailableInSolveExecs() {
		for (PSSExecKind k : PSSExecKind.values())
			assertEquals(!SOLVE_EXECS.contains(k), PSSPlatformQualifier.target.isAvailable(k), k.toString());
	}

	@Test
	void solveFunctionIsNotAvailableInBodyRunStartRunEnd() {
		for (PSSExecKind k : PSSExecKind.values())
			assertEquals(!NO_SOLVE_FUNCTION.contains(k), PSSPlatformQualifier.solve.isAvailable(k), k.toString());
	}

	@Test
	void solveExecsAreInitDownInitUpPreSolvePostSolve() {
		for (PSSExecKind k : PSSExecKind.values())
			assertEquals(SOLVE_EXECS.contains(k), PSSPlatformQualifier.isSolveExec(k), k.toString());
	}
}
