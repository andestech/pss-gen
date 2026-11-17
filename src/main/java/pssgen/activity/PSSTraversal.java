package pssgen.activity;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSFlowRefInst;

public class PSSTraversal {
	PSSActionInst		m_inst;
	/** 0 for a traversal of the activity; for an inferred action, its place in the chain */
	private final int m_depth;
	/** for an inferred action, the input of a traversal of the activity its chain serves */
	private final PSSFlowRefInst m_origin;
	/** whether the traversal of its action has started */
	boolean m_started;

	PSSTraversal(PSSActionInst inst) {
		this(inst, 0, null);
	}

	PSSTraversal(PSSActionInst inst, int depth, PSSFlowRefInst origin) {
		m_inst = inst;
		m_depth = depth;
		m_origin = origin;
	}

	public PSSActionInst getInst() {
		return m_inst;
	}

	int getDepth() {
		return m_depth;
	}

	PSSFlowRefInst getOrigin() {
		return m_origin;
	}
}
