package pssgen.activity;

import java.util.*;

import pssgen.expr.PSSMemberPathElemExpression;
import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSScope;
import pssgen.inst.PSSStructInst;
import pssgen.model.PSSActionModel;
import pssgen.solver.PSSFlowDefaults;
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
		PSSActionInst action = enclosingAction(action_inst);
		// every evaluation of an activity starts at the traversal of an action
		// (PSSActionModel.traverse), which is above the statement
		if (action == null)
			PSSMessage.Fatal("bind statement evaluated outside an action: " + m_text);

		List<PSSFlowRefInst> refs = new ArrayList<PSSFlowRefInst>();
		PSSFlowRefInst src_inst = operand(action_inst, m_bind_id, "BIND-0001", "source", refs);
		src_inst.rejectUnsupportedKind();
		List<PSSFlowRefInst> operands = new ArrayList<PSSFlowRefInst>();
		operands.add(src_inst);
		for (int i=0; i<m_items.size(); i++) {
			String dst_id = m_items.get(i);
			PSSFlowRefInst dst_inst = operand(action_inst, dst_id, "BIND-0002", "destination", refs);
			dst_inst.rejectUnsupportedKind();
			// PSS 3.1 Section 11.9.1 a): "Reference fields that are bound shall be of the
			// same object type."
			if (dst_inst.getTypeModel() != src_inst.getTypeModel())
				PSSMessage.Error("PSS 3.1 Section 11.9.1", m_where
					+ "reference fields that are bound shall be of the same object type: '" + m_bind_id
					+ "' is of type '" + src_inst.getTypeModel().getId() + "' and '" + dst_id + "' of type '"
					+ dst_inst.getTypeModel().getId() + "': '" + m_text + "'");
			operands.add(dst_inst);
		}

		PSSStructInst object = isHierarchical(action, operands)
			? bindHierarchical(action_inst, action, operands)
			: join(action_inst, action, refs);

		// PSS 3.1 Section 13.1.11 h): references whose defaults contradict cannot refer
		// to one object, which the bind makes them, whether or not they are traversed. The
		// defaults of a reference include the with block of its traversal, which a traversal
		// statement behind the bind attaches, so they are compared when the evaluation of
		// the activity is complete (PSSFlowDefaults.checkBinds).
		if (object != null)
			action.addBoundObject(object);
	}

	/** Whether an operand is a reference of action itself, which makes the bind hierarchical (PSS 3.1 Section 11.10). */
	private static boolean isHierarchical(PSSActionInst action, List<PSSFlowRefInst> operands) {
		for (PSSFlowRefInst ref : operands) {
			if (ref.getParent() == action)
				return true;
		}
		return false;
	}

	/**
	 * Binds the operands of a hierarchical bind to a new object of their own, and records
	 * the error that stops the run. The compound's reference is not joined with the
	 * object it already refers to: that object has the outer producer or consumer, so a
	 * join would make a delegated output a second producer, and the defaults of the
	 * operands are compared among themselves, with this statement.
	 *
	 * @return the object, or null when it is not a struct instance
	 */
	private PSSStructInst bindHierarchical(PSSInst action_inst, PSSActionInst action, List<PSSFlowRefInst> operands) {
		PSSInst flowobj = operands.get(0).getTypeModel().declInst("", true);
		action_inst.addInst(flowobj);
		PSSFlowJoin rules = PSSFlowJoin.ofBind(m_where, m_text);
		List<PSSFlowRefInst> bound = new ArrayList<PSSFlowRefInst>();
		for (PSSFlowRefInst ref : operands) {
			for (PSSFlowRefInst other : bound)
				rules.rejectInputAndOutput(other, ref);
			bound.add(ref);
			for (PSSFlowRefInst r : PSSFlowJoin.traversalRefs(ref)) {
				r.bind(flowobj);
				r.setBindSource(m_where, m_text);
			}
		}
		recordHierarchical(action, operands);
		if (!(flowobj instanceof PSSStructInst))
			return null;
		PSSStructInst object = (PSSStructInst) flowobj;
		object.setBindSource(m_where, m_text);
		return object;
	}

	/**
	 * Records on action the error for a hierarchical bind. PSS 3.1 Section 11.10: the
	 * compound action's reference is the first operand, and a sub-action reference bound
	 * to it has its direction. Every other form, delegation to a sub-action, gives a flow
	 * that is not implemented.
	 */
	private void recordHierarchical(PSSActionInst action, List<PSSFlowRefInst> operands) {
		PSSFlowRefInst own = operands.get(0);
		// a second reference of the compound written after its first one is a form the
		// rules do not name, reported as unsupported below
		for (int i = 1; i < operands.size() && own.getParent() != action; i++) {
			PSSFlowRefInst ref = operands.get(i);
			if (ref.getParent() == action) {
				action.recordHierarchicalBind("PSS 3.1 Section 11.10", m_where + "the compound action's input/output"
					+ " shall be the first argument to the bind statement: '" + PSSFlowDefaults.name(ref, action)
					+ "' is not: '" + m_text + "'");
				return;
			}
		}
		for (int i = 1; i < operands.size(); i++) {
			PSSFlowRefInst ref = operands.get(i);
			if (ref.getParent() == action || ref.isOutput() == own.isOutput())
				continue;
			String sub = "'" + PSSFlowDefaults.name(ref, action) + "'";
			String mine = "'" + PSSFlowDefaults.name(own, action) + "'";
			action.recordHierarchicalBind("PSS 3.1 Section 11.10", m_where + (own.isOutput()
				? "no other sub-action in the compound action's activity may have an input explicitly hierarchically"
					+ " bound to the compound action's buffer output object: the bind binds input " + sub
					+ " to output " + mine
				: "no sub-action in the compound action's activity may have an output that is explicitly"
					+ " hierarchically bound to the compound action's input object: the bind binds output " + sub
					+ " to input " + mine)
				+ ": '" + m_text + "'");
			return;
		}
		action.recordHierarchicalBind("UNSUPPORTED", m_where
			+ PSSMessage.unsupported("hierarchical flow object binding (PSS 3.1 Section 11.10)", m_text));
	}

	/**
	 * Makes the operands, and the same references of every traversal of their action
	 * handles, refer to one object. PSS 3.1 Section 11.9: a bind statement states that
	 * the fields reference the same object, so a reference that an earlier statement bound
	 * brings the references bound with it: the objects the operands refer to become one
	 * (see PSSFlowJoin.join). The object then belongs to no single traversal, as the
	 * statement names the handles.
	 *
	 * @param action the action whose activity holds the statement
	 * @param refs   the operands and the same references of the traversals (see operand)
	 * @return the object, or null when it is not a struct instance
	 */
	private PSSStructInst join(PSSInst action_inst, PSSActionInst action, List<PSSFlowRefInst> refs) {
		PSSStructInst object = PSSFlowJoin.ofBind(m_where, m_text).join(action_inst, action, refs, action);
		if (object != null)
			object.setOfTraversal(false);
		return object;
	}

	/**
	 * Resolves an operand of the statement, and adds to refs the reference it names in
	 * each traversal of the action handles on its path (see PSSFlowJoin.traversalRefs).
	 * PSS 3.1 Section 11.8.3: an action handle declared at the top-level scope of a
	 * compound action can be referenced from outside it, so a path can go through the
	 * handle of a compound action that is not traversed yet, whose sub-action handles are
	 * then made (PSSActionInst.subHandle): w.a2.o names the reference o of the sub-action
	 * a2 of each traversal of w, whether or not w is traversed when the statement is
	 * evaluated. 'this.' in front of the path names the action that holds the statement
	 * (13.1.4), whose handle the path starts from, as without it.
	 *
	 * @param scope the scope of the statement
	 * @param path  the operand as written
	 * @param code  the message code for an operand that is not found
	 * @param role  "source" or "destination", for the message
	 * @param refs  the list to add the references to
	 * @return the reference the operand names in the first traversal
	 */
	private PSSFlowRefInst operand(PSSInst scope, String path, String code, String role, List<PSSFlowRefInst> refs) {
		PSSInst inst = scope.findInstance(path, PSSScope.Context.FLOW_REF);
		String prefix = path.startsWith("this.") ? "this." : "";
		String[] head = path.substring(prefix.length()).split("\\.", 2);
		if (head.length == 2 && (inst == null || head[1].indexOf('.') >= 0)) {
			PSSInst first = scope.findInstance(prefix + head[0], PSSScope.Context.FLOW_REF);
			if (first instanceof PSSActionInst) {
				PSSFlowRefInst ref = null;
				for (PSSActionInst t : ((PSSActionInst) first).getTraversals()) {
					PSSFlowRefInst r = flowRef(subPath(t, head[1], path, code, role), path);
					t.recordBoundPath(head[1], r);
					addRefs(refs, r);
					if (ref == null)
						ref = r;
				}
				return ref;
			}
		}
		if (inst == null) {
			PSSActionInst holder = enclosingAction(scope);
			if (holder != null)
				rejectLabel(holder, head[0]);
			notFound(code, role, path);
		}
		PSSFlowRefInst ref = flowRef(inst, path);
		addRefs(refs, ref);
		return ref;
	}

	/**
	 * The instance at rest below action, through its sub-action handles; stops the run
	 * when an element is not found.
	 */
	private PSSInst subPath(PSSActionInst action, String rest, String path, String code, String role) {
		String[] tokens = rest.split("\\.");
		PSSActionInst a = action;
		for (int i = 0; i < tokens.length - 1; i++) {
			PSSActionInst next = a.subHandle(tokens[i]);
			if (next == null) {
				rejectLabel(a, tokens[i]);
				notFound(code, role, path);
			}
			a = next;
		}
		String last = tokens[tokens.length - 1];
		PSSInst inst = a.findInstanceUnder(last);
		if (inst == null)
			inst = a.subHandle(last);
		if (inst == null) {
			rejectLabel(a, last);
			notFound(code, role, path);
		}
		return inst;
	}

	/** Stops the run when id is a label in the activity of action, a path PSSGen does not implement. */
	private void rejectLabel(PSSActionInst action, String id) {
		if (!(action.getTypeDecl() instanceof PSSActionModel))
			return;
		Boolean label = ((PSSActionModel) action.getTypeDecl()).activityLabel(id);
		if (label != null)
			PSSMessage.Error("UNSUPPORTED", m_where + PSSMessage.unsupported(label
				? PSSMemberPathElemExpression.LABELED_TRAVERSAL_HANDLE
				: PSSMemberPathElemExpression.NAMED_SUB_ACTIVITY_REFERENCE, m_text));
	}

	private void notFound(String code, String role, String path) {
		PSSMessage.Error(code, m_where + "Cannot find " + role + " instance '" + path + "': '" + m_text + "'");
	}

	/**
	 * inst as a flow object reference. PSS 3.1 Section 11.9: a bind statement connects
	 * input and output fields of actions.
	 */
	private PSSFlowRefInst flowRef(PSSInst inst, String path) {
		if (!(inst instanceof PSSFlowRefInst))
			PSSMessage.Error("PSS 3.1 Section 11.9", m_where + "a bind statement connects input and output fields"
				+ " of actions: '" + path + "' is not one: '" + m_text + "'");
		return (PSSFlowRefInst) inst;
	}

	private static void addRefs(List<PSSFlowRefInst> refs, PSSFlowRefInst ref) {
		for (PSSFlowRefInst r : PSSFlowJoin.traversalRefs(ref)) {
			if (!refs.contains(r))
				refs.add(r);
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
