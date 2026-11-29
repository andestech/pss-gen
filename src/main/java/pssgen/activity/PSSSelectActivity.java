package pssgen.activity;

import java.math.BigInteger;
import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.util.PSSMessage;

public class PSSSelectActivity extends PSSActivity {

	private static final BigInteger MAX_TOTAL = BigInteger.valueOf(Integer.MAX_VALUE);

	ArrayList<PSSSelectBranchActivity> m_list;
	private final String m_where;

	public PSSSelectActivity() {
		this("");
	}

	/**
	 * @param where the location of the select statement, as the head of an error message
	 *              prints it, or "" for a select written in no file
	 */
	public PSSSelectActivity(String where) {
		m_list = new ArrayList<PSSSelectBranchActivity>();
		m_where = where;
	}

	public void evalActivity(PSSInst inst) {
		for (int i=0; i<m_list.size(); i++) {
			m_list.get(i).flushBeforeWeight(inst);
		}

		ArrayList<Integer> weight_list = new ArrayList<Integer>();
		BigInteger total = BigInteger.ZERO;
		int enabled = 0;

		for (int i=0; i<m_list.size(); i++) {
			PSSSelectBranchActivity branch = m_list.get(i);
			BigInteger weight = BigInteger.ZERO;
			if (branch.isEnabled(inst)) {
				enabled++;
				weight = branch.getWeight(inst);
				// PSS 3.1 Section 11.4.4.1 d): a weight is a non-negative integer value.
				if (weight.signum() < 0) {
					PSSMessage.Error("PSS 3.1 Section 11.4.4.1", m_where + "a branch of the select has the weight "
							+ weight + "; a weight is a non-negative integer value");
				}
			}
			total = total.add(weight);
			weight_list.add(weight.min(MAX_TOTAL).intValue());
		}

		// PSS 3.1 Section 11.4.4.1 d), f): one of the enabled branches is chosen, with the
		// probability of its weight over the sum of their weights, so a select with no
		// enabled branch, or whose enabled weights add up to 0, has no branch to choose.
		if (enabled == 0) {
			PSSMessage.Error("PSS 3.1 Section 11.4.4.1", m_where
					+ "every guard condition of the select is false; a select shall have an enabled branch");
		}
		if (total.signum() == 0) {
			PSSMessage.Error("PSS 3.1 Section 11.4.4.1", m_where
					+ "the weights of the enabled branches of the select add up to 0; no branch can be chosen");
		}
		if (total.compareTo(MAX_TOTAL) > 0) {
			PSSMessage.Error("UNSUPPORTED", m_where + "a select whose weights add up to more than " + MAX_TOTAL
					+ " is not yet supported: the weights of its enabled branches add up to " + total);
		}

		int total_weight = total.intValue();
		int rand_weight = inst.run().random().nextInt(0, total_weight-1);

		total_weight = 0;

		for (int i=0; i<m_list.size(); i++) {
			int weight = weight_list.get(i);
			total_weight += weight;
			if ((weight != 0) && (rand_weight < total_weight)) {
				PSSSelectBranchActivity branch = m_list.get(i);
				branch.evalActivity(inst);
				break;
			}
		}

	}

	public void addBranch(PSSSelectBranchActivity branch) {
		m_list.add(branch);
		branch.setParent(this);
	}

	public void dump(String indent) {
		System.out.println(indent + "select {");
		for (int i=0; i<m_list.size(); i++) {
			PSSSelectBranchActivity branch = m_list.get(i);
			branch.dump(indent + "\t");
		}
		System.out.println(indent + "}");

	}
}
