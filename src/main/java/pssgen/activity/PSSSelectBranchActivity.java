package pssgen.activity;

import java.util.*;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSTyped;
import pssgen.inst.PSSInst;
import pssgen.value.PSSVal;

public class PSSSelectBranchActivity extends PSSActivity {
	PSSActivity m_stmt;
	PSSExpression m_cond;
	PSSExpression m_weight;

	public PSSSelectBranchActivity(PSSActivity stmt, PSSExpression cond, PSSExpression weight) {
		m_cond = cond;
		m_weight = weight;
		m_stmt = stmt;
		m_stmt.setParent(this);
	}

	public void evalActivity(PSSInst inst) {
		m_stmt.evalActivity(inst);
	}

	/**
	 * Traverses the sub-actions recorded so far when the guard or the weight of this
	 * branch reads a value (see {@link PSSActivity#flushBefore}).
	 *
	 * @param inst the instance the select statement is evaluated in
	 */
	public void flushBeforeWeight(PSSInst inst) {
		flushBefore(inst, m_cond, m_weight);
	}

	public int getWeight(PSSInst inst) {
		int base = 1;
		boolean cond = true;

		if (m_cond != null) {
			cond = PSSTyped.value(m_cond, inst).toBool();
		}

		if (cond) {
			if (m_weight != null) {
				PSSVal w = PSSTyped.value(m_weight, inst);
				return w.toInt();
			}
			else {
				return 1;
			}
		}
		else {
			return 0;
		}
	}

	public void dump(String indent) {
		m_stmt.dump(indent + "\t");
	}
}
