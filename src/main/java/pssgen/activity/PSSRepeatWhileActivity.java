package pssgen.activity;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSTyped;
import pssgen.inst.PSSInst;
import pssgen.util.PSSMessage;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSVal;

/**
 * The activity statement 'repeat activity_stmt while ( expression ) ;' (PSS 3.1 Section
 * 11.4.2): the body is evaluated, then the condition, and the body again as long as the
 * condition is true.
 */
public class PSSRepeatWhileActivity extends PSSActivity {

	private PSSExpression m_cond;
	private PSSActivity m_stmt;

	public PSSRepeatWhileActivity(PSSExpression cond, PSSActivity stmt) {
		m_cond = cond;
		m_stmt = stmt;
		m_stmt.setParent(this);
	}

	public void evalActivity(PSSInst inst) {
		PSSVal cond;
		do {
			m_stmt.evalActivity(inst);
			// PSS 3.1 Section 11.4.2.1 c): "expression is evaluated after the execution of
			// each set in the repeat-while block", so the traversals of the body come first.
			flushBefore(inst, m_cond);
			cond = PSSTyped.value(m_cond, inst);
			// PSS 3.1 Section 11.4.2.1 a): "expression shall be of type bool."
			if (!(cond instanceof PSSBoolVal))
				PSSMessage.Error("PSS 3.1 Section 11.4.2", "the condition '" + m_cond.getText() + "' of an activity repeat-while shall be of type bool");
		} while (cond.toBool());
	}

	public void dump(String indent) {
		System.out.println(indent + "repeat {");
		m_stmt.dump(indent + "\t");
		System.out.println(indent + "} while (" + m_cond.getText() + ")");
	}

	public final PSSExpression getCond() {
		return m_cond;
	}

	public final PSSActivity getStmt() {
		return m_stmt;
	}
}
