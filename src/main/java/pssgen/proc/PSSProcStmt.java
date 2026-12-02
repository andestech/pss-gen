package pssgen.proc;

import pssgen.inst.PSSInst;
import pssgen.model.PSSExecKind;
import pssgen.model.PSSModel;
import pssgen.util.PSSException;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;

public class PSSProcStmt extends PSSModel {

	/** the location of the statement as "file:line:col: ", or empty */
	private String m_where = "";

	public PSSProcStmt() {
		super("");
	}

	/**
	 * Records where the statement is written.
	 *
	 * @param where the location as "file:line:col: ", or empty
	 */
	public void setWhere(String where) {
		m_where = where == null ? "" : where;
	}

	/** @return the location of the statement as "file:line:col: ", or empty */
	public String getWhere() {
		return m_where;
	}

	/**
	 * Evaluates this statement as eval(inst, exec_kind) does. A PSS-ERROR that it raises
	 * without a location gets the location of this statement: many checks of an
	 * instance or a value (e.g. the size of an array that is assigned) do not know which
	 * statement they run for.
	 */
	public final void evalLocated(PSSInst inst, PSSExecKind exec_kind) {
		PSSRun run = enterSite(inst);
		try {
			eval(inst, exec_kind);
		} catch (PSSException e) {
			throw e.at(m_where);
		} finally {
			if (run != null)
				run.leaveSite();
		}
	}

	/** Evaluates this statement as eval(inst) does, located as evalLocated(inst, exec_kind) is. */
	public final void evalLocated(PSSInst inst) {
		PSSRun run = enterSite(inst);
		try {
			eval(inst);
		} catch (PSSException e) {
			throw e.at(m_where);
		} finally {
			if (run != null)
				run.leaveSite();
		}
	}

	/**
	 * Makes this statement the site of the [INT-OVERFLOW] warnings of its evaluation
	 * (PSSRun.enterSite) when the run asks for them.
	 *
	 * @return the run whose site was entered, or null when none was
	 */
	private PSSRun enterSite(PSSInst inst) {
		PSSRun run = inst.runOrNull();
		if (run == null || !run.warnsIntOverflow())
			return null;
		run.enterSite(m_where);
		return run;
	}

	public void eval(PSSInst inst, PSSExecKind exec_kind) {
		eval(inst);
	}

	public void eval(PSSInst inst) throws PSSReturnException {
		PSSMessage.Fatal(getClass().getSimpleName() + "::eval is not implemented");
	}

	public void dump(String indent) {
		System.out.println(indent + "stmt");
	}

	/**
	 * Reports a break or continue that reached the end of an exec block or a
	 * function body, that is, one that is not inside a loop statement.
	 *
	 * The error has the location of the break or continue statement, not that of the
	 * statement that calls the function it is written in.
	 *
	 * @param keyword "break" or "continue"
	 * @param where the location of the statement as "file:line:col: ", or empty
	 */
	public static void outsideLoop(String keyword, String where) {
		PSSMessage.Error("PSS 3.1 Section 20.7.11", where + "'" + keyword
			+ "' may only appear within a loop statement (repeat, repeat-while or foreach)");
	}
}
