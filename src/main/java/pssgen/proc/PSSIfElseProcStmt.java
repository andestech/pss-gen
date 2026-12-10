package pssgen.proc;

import java.util.*;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSTyped;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSNamespaceInst;
import pssgen.value.PSSVal;

public class PSSIfElseProcStmt extends PSSProcStmt {

	private PSSExpression m_cond;
	private PSSProcStmt m_true_stmt;
	private PSSProcStmt m_false_stmt;

	public PSSIfElseProcStmt(PSSExpression cond, PSSProcStmt true_stmt, PSSProcStmt false_stmt) {
		m_cond = cond;
		m_true_stmt = true_stmt;
		m_false_stmt = false_stmt;
	}

	@Override
	public void eval(PSSInst inst) {
		PSSVal cond = PSSTyped.value(m_cond, inst);

		PSSNamespaceInst body_inst = new PSSNamespaceInst("");
		inst.addInst(body_inst);
		if (cond.toBool()) {
			m_true_stmt.evalLocated(body_inst);
		} else {
			if (m_false_stmt != null) {
				m_false_stmt.evalLocated(body_inst);
			}
		}
	}

	@Override
	public String getText() {
		return "if (" + m_cond.getText() + ")" + "{ " + m_true_stmt.getText() + " }"
				+ (m_false_stmt == null ? "" : " else {" + m_false_stmt.getText() + " }");
	}

	@Override
	public void dump(String indent) {
		String str_cond = m_cond.getText();

		System.out.println(indent + "if (" + str_cond + ") {");
		m_true_stmt.dump(indent + "\t");
		System.out.println(indent + "}");

		if (m_false_stmt != null) {
			System.out.println(indent + "else {");
			m_false_stmt.dump(indent + "\t");
			System.out.println(indent + "}");
		}
	}

	public final PSSExpression getCond() {
		return m_cond;
	}

	public final PSSProcStmt getTrueStmt() {
		return m_true_stmt;
	}

	public final PSSProcStmt getFalseStmt() {
		return m_false_stmt;
	}
}
