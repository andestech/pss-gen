package pssgen.activity;

import java.util.*;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSScope;
import pssgen.inst.PSSStructInst;
import pssgen.model.PSSModel;
import pssgen.model.PSSStructKind;
import pssgen.model.PSSStructModel;
import pssgen.util.PSSMessage;

public class PSSBindActivity extends PSSActivity {

	String m_bind_id;
	private ArrayList<String> m_items;
	/** "file:line:col: " of the bind statement, or "" for one parsed from no file */
	private transient String m_where = "";
	/** the bind statement as written, without white space */
	private transient String m_text;


	public PSSBindActivity(String bind_id) {
		m_bind_id = bind_id;
		m_items = new ArrayList<String>();
	}

	/**
	 * Sets the source of this bind statement, which an error message quotes.
	 *
	 * @param where "file:line:col: " of the statement, or "" for one parsed from no file
	 * @param text  the statement as written, without white space
	 */
	public void setSource(String where, String text) {
		m_where = where;
		m_text = text;
	}

	public void addBindItem(String item) {
		m_items.add(item);
	}

	public void evalActivity(PSSInst action_inst) {
		PSSFlowRefInst src_inst = (PSSFlowRefInst) action_inst.findInstance(m_bind_id, PSSScope.Context.FLOW_REF);

		if (src_inst == null) {
			PSSMessage.Error("BIND-0001", "Cannot find source instance'" + m_bind_id + "'");
		}
		// Decleare Child Insts (input/out instance should be random)
		PSSModel type_model = src_inst.getTypeModel();
		PSSInst flowobj = type_model.declInst("", true);

		action_inst.addInst(flowobj);

		bindTraversals(src_inst, flowobj);

		List<PSSFlowRefInst> bound = new ArrayList<PSSFlowRefInst>();
		bound.add(src_inst);
		for (int i=0; i<m_items.size(); i++) {
			String dst_id = m_items.get(i);
			PSSFlowRefInst dst_inst = (PSSFlowRefInst) action_inst.findInstance(dst_id, PSSScope.Context.FLOW_REF);
			if (dst_inst == null) {
				PSSMessage.Error("BIND-0002", "Cannot find destination instance'" + dst_id + "'");
			}
			for (PSSFlowRefInst other : bound)
				rejectInputAndOutput(other, dst_inst);
			bound.add(dst_inst);
			bindTraversals(dst_inst, flowobj);
		}

		// PSS 3.1 Section 13.1.11 h): references whose defaults contradict cannot refer
		// to one object, which the bind makes them, whether or not they are traversed. The
		// defaults of a reference include the with block of its traversal, which a traversal
		// statement behind the bind attaches, so they are compared when the evaluation of
		// the activity is complete (PSSFlowDefaults.checkBinds).
		if (flowobj instanceof PSSStructInst) {
			PSSStructInst object = (PSSStructInst) flowobj;
			object.setBindSource(m_where, m_text);
			PSSActionInst action = enclosingAction(action_inst);
			// every evaluation of an activity starts at the traversal of an action
			// (PSSActionModel.traverse), which is above the statement
			if (action == null)
				PSSMessage.Fatal("bind statement evaluated outside an action: " + m_text);
			action.addBoundObject(object);
		}
	}

	/** The action whose activity holds a statement evaluated in scope: scope or an instance above it. */
	private static PSSActionInst enclosingAction(PSSInst scope) {
		for (PSSInst x = scope; x != null; x = x.getParent()) {
			if (x instanceof PSSActionInst)
				return (PSSActionInst) x;
		}
		return null;
	}

	/**
	 * PSS 3.1 Section 9.3.1.1 f): an action may not have the same buffer object as both
	 * an input and an output, which a bind of its input to its own output would make.
	 */
	private void rejectInputAndOutput(PSSFlowRefInst a, PSSFlowRefInst b) {
		if (a.getParent() != b.getParent() || a.isOutput() == b.isOutput())
			return;
		PSSModel type = a.getTypeModel();
		if (!(type instanceof PSSStructModel) || ((PSSStructModel) type).getStructKind() != PSSStructKind.BUFFER)
			return;
		PSSFlowRefInst input = a.isOutput() ? b : a;
		PSSFlowRefInst output = a.isOutput() ? a : b;
		PSSMessage.Error("PSS 3.1 Section 9.3.1.1", m_where + "an action may not have the same buffer object as"
				+ " both an input and an output: the bind makes '" + input.getId() + "' and '" + output.getId()
				+ "' of '" + a.getParent().getId() + "' one object: '" + m_text + "'");
	}

	/**
	 * Binds ref, and the same reference of every traversal instance its action handle has
	 * recorded: a bind statement names the handle, which each traversal of it shares.
	 *
	 * @param ref     a flow object reference of an action
	 * @param flowobj the flow object to bind
	 */
	private static void bindTraversals(PSSFlowRefInst ref, PSSInst flowobj) {
		ref.bind(flowobj);
		if (ref.getParent() instanceof PSSActionInst) {
			for (PSSActionInst t : ((PSSActionInst) ref.getParent()).getTraversals()) {
				PSSInst r = t.findInstanceUnder(ref.getId());
				if (r instanceof PSSFlowRefInst) {
					((PSSFlowRefInst) r).bind(flowobj);
				}
			}
		}
	}

	public void dump (String indent) {

		for (int i=0; i<m_items.size(); i++) {
			String item = m_items.get(i);
			System.out.println(indent + "bind " +  m_bind_id + " " + item);
		}
	}

	public final ArrayList<String> getItems() {
		return m_items;
	}
}
