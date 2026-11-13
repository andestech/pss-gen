package pssgen.proc;

import pssgen.inst.PSSInst;

/**
 * The empty statement {@code ;} of procedural code (PSS 3.1 Annex B.7,
 * stmt_terminator in procedural_stmt). It does nothing, so a body or branch that is
 * only {@code ;} is empty.
 */
public class PSSEmptyProcStmt extends PSSProcStmt {

	@Override
	public void eval(PSSInst inst) {
	}

	@Override
	public String getText() {
		return ";";
	}

	@Override
	public void dump(String indent) {
		System.out.println(indent + getText());
	}

	@Override
	public String toString() {
		return getText();
	}
}
