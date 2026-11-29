package pssgen.activity;

import java.util.*;

import pssgen.inst.PSSInst;

public class PSSScheduleActivity extends PSSActivity {

	ArrayList<PSSActivity> m_list;
	/** the file, line and column of the statement, as a message starts with them */
	private final String m_where;

	public PSSScheduleActivity(String where) {
		m_list = new ArrayList<PSSActivity>();
		m_where = where;
	}

	public void addActivity(PSSActivity stmt) {
		m_list.add(stmt);
		stmt.setParent(this);
	}

	public void evalActivity(PSSInst inst) {
		ArrayList<Integer> schedule = inst.run().random().nextSchedule(m_list.size());

		// The order drawn is the order of the sub-activities unless an action of one inputs
		// an output of an action of another (see PSSTraversalList.beginSchedule).
		PSSTraversalList recorded = inst.recordedTraversals();
		recorded.beginSchedule(m_where);
		try {
			for (int i=0; i<m_list.size(); i++) {
				int index = schedule.get(i);
				PSSActivity stmt = m_list.get(index);
				recorded.nextScheduled();
				stmt.evalActivity(inst);
			}
		} finally {
			recorded.endSchedule();
		}
	}

	public void dump(String indent) {
		System.out.println(indent + "schedule {");
		for (int i=0; i<m_list.size(); i++) {
			PSSActivity stmt = m_list.get(i);
			stmt.dump(indent + "\t");
		}
		System.out.println(indent + "}");
	}
}
