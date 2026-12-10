package pssgen.inst;

import java.util.*;

import pssgen.activity.PSSTraversalList;

public class PSSRepeatInst extends PSSInst {

	public PSSRepeatInst() {
		super("", "", false);
	}

	public void addTraversal(PSSActionInst t) {
		getParent().addTraversal(t);
	}
	public void addSequentialTraversal(PSSActionInst t) {
		getParent().addSequentialTraversal(t);
	}
	public void flushTraversals() {
		getParent().flushTraversals();
	}
	public PSSTraversalList recordedTraversals() {
		return getParent().recordedTraversals();
	}
}

