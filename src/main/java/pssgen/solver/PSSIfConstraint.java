package pssgen.solver;

import java.util.*;

import pssgen.expr.PSSExpression;
import pssgen.inst.PSSInst;
import pssgen.util.PSSException;
import pssgen.value.PSSVal;

public class PSSIfConstraint extends PSSConstraint {
	PSSExpression m_cond;
	ArrayList<PSSConstraint> m_true;
	ArrayList<PSSConstraint> m_false;

	public PSSIfConstraint(PSSExpression expression) {
		m_cond = expression;
		m_true = new ArrayList<PSSConstraint>();
		m_false = new ArrayList<PSSConstraint>();
	}
	@Override
	public boolean callFree() {
		return callFree(m_cond) && callFree(m_true) && callFree(m_false);
	}

	public void addTrueConstraint(List<PSSConstraint> c_list) {
		for (var item : c_list) {
			addTrueConstraint(item);
		}
	}
	public void addTrueConstraint(PSSConstraint node) {
		m_true.add(node);
		node.setParent(this);
	}
	public void addFalseConstraint(List<PSSConstraint> c_list) {
		for (var item : c_list) {
			addFalseConstraint(item);
		}
	}
	public void addFalseConstraint(PSSConstraint node) {
		m_false.add(node);
		node.setParent(this);
	}

	public PSSDomainMap deduceDomainList(ArrayList<PSSConstraint> list, PSSInst var) {
		PSSDomainMap result = new PSSDomainMap();
		for (int i=0; i<list.size(); i++) {
			PSSConstraint c = list.get(i);
			PSSDomainMap tmp = c.deduceDomain(var);
			if (tmp != null) {
				result.joinIn(tmp);
			}
		}
		return result;
	}

	public PSSDomainMap deduceDomain(PSSInst var) {
		PSSDomainMap domain_map;

		PSSVal cond = m_cond.eval(var);
		if (cond.toBool() == true) {
			domain_map = deduceDomainList(m_true, var);
		} else {
			domain_map = deduceDomainList(m_false, var);
		}

		return domain_map;
	}
	private boolean validate_list(PSSInst var, ArrayList<PSSConstraint> list) {
		for (int i=0; i<list.size(); i++) {
			PSSConstraint c = list.get(i);
			if (c.validate(var) == false) {
				m_unmet = c.rejecting();
				return false;
			}
		}
		return true;
	}

	public boolean validate(PSSInst var) {
		m_unmet = null;
		PSSVal cond = m_cond.eval(var);
		
		if (cond.toBool()) {
			return validate_list(var, m_true);
		}
		else {
			return validate_list(var, m_false);
		}
	}

	@Override
	void probe(PSSInst var) {
		probeAll(m_cond.eval(var).toBool() ? m_true : m_false, var);
	}

	/** probe() of each constraint of a body, for PSSConstraint.probe() */
	static void probeAll(List<PSSConstraint> body, PSSInst var) {
		for (PSSConstraint c : body) {
			try {
				c.probe(var);
			} catch (RuntimeException e) {
				if (PSSException.isFailedDraw(e))
					throw e;
			}
		}
	}

	/** the constraint of the branch taken that the last validate() found not to hold */
	private transient PSSConstraint m_unmet;

	@Override
	PSSConstraint rejecting() {
		return m_unmet != null ? m_unmet : this;
	}

	public String getText() {
		return new String("if (" + m_cond.getText() + ")");
	}

	public void dump(String indent) {
		System.out.println(indent + "if (" + m_cond.getText() + ")");
	}
}
