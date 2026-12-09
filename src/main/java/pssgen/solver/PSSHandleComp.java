package pssgen.solver;

import java.util.*;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSInst;
import pssgen.model.PSSActionModel;
import pssgen.util.PSSException;
import pssgen.util.PSSMessage;

/**
 * The member constraints of an action on the comp of one of its sub-action handles, as
 * 'h.comp == comp.s2' (PSS 3.1 Sections 13.4.5, 13.4.8). Such a constraint is vacuously
 * satisfied while the handle is uninitialized, and binds once the handle is traversed,
 * where its component context is chosen (Section 11.3.1.1 f)). So it is taken out of the
 * solve of the action that declares it and given to the solve of each traversal of the
 * handle, evaluated in the declaring action: there it filters the context candidates as
 * a constraint of the with block on comp does (PSSComponentRefInst.keepFeasible).
 * <p>
 * A constraint is taken so when the first names of its reference paths
 * (PSSConstraint.heads) name exactly one sub-action handle of the action and every path
 * from that name reads its comp next. A constraint that names two handles, an element of
 * a handle array or a field of the handle stays in the solve of the action, which
 * reports it.
 */
public final class PSSHandleComp {

	private PSSHandleComp() {
	}

	/**
	 * The handle of holder whose comp c alone reads of its handles, or null when c is not
	 * taken to the traversal of a handle (see the class comment).
	 *
	 * @param holder the action whose type declares c
	 * @param c      a member constraint of the type of holder
	 * @return the name of the handle, or null
	 */
	static String handleOf(PSSActionInst holder, PSSConstraint c) {
		Map<String, Boolean> heads = c.heads();
		if (!heads.containsValue(Boolean.TRUE))
			return null;
		String handle = null;
		for (Map.Entry<String, Boolean> e : heads.entrySet()) {
			if (!isHandle(holder, e.getKey()))
				continue;
			if (handle != null || !e.getValue())
				return null;
			handle = e.getKey();
		}
		return handle;
	}

	/** True when name is a sub-action handle of holder: a field of an action type. */
	private static boolean isHandle(PSSActionInst holder, String name) {
		for (PSSInst child : holder.getInsts()) {
			if (child instanceof PSSActionInst && name.equals(child.getId()))
				return true;
		}
		return false;
	}

	/**
	 * list without the constraints that are taken to the traversal of a handle.
	 *
	 * @param holder an action
	 * @param list   the member constraints of the type of holder
	 * @return list itself when it holds none
	 */
	public static PSSConstraintList withoutDeferred(PSSActionInst holder, PSSConstraintList list) {
		PSSConstraintList out = null;
		for (int i = 0; i < list.size(); i++) {
			PSSConstraint c = list.get(i);
			if (handleOf(holder, c) != null) {
				if (out == null) {
					out = new PSSConstraintList();
					for (int j = 0; j < i; j++)
						out.add(list.get(j));
				}
			} else if (out != null) {
				out.add(c);
			}
		}
		return out == null ? list : out;
	}

	/**
	 * Gives solver, which solves sub, the member constraints that the action holding the
	 * handle that sub is a traversal of declares on the comp of that handle, each in the
	 * scope of the holder, where the handle names sub.
	 *
	 * @param solver the solver of sub
	 * @param sub    an action that is about to be solved
	 */
	public static void addTo(PSSSolver solver, PSSActionInst sub) {
		PSSActionInst holder = holderOf(sub);
		if (holder == null)
			return;
		PSSConstraintList list = new PSSConstraintList();
		for (PSSConstraint c : constraintsOn(holder, sub))
			list.add(c);
		if (list.size() > 0)
			solver.add(holder, list);
	}

	/**
	 * Whether the constraints that addTo gives the solve of sub call nothing (see
	 * PSSConstraint.callFree).
	 *
	 * @param sub an action that is not solved yet
	 * @return whether those constraints call no function or method
	 */
	public static boolean callFree(PSSActionInst sub) {
		PSSActionInst holder = holderOf(sub);
		return holder == null || PSSConstraint.callFree(constraintsOn(holder, sub));
	}

	/** The action that holds the handle that sub is a traversal of, or null. */
	private static PSSActionInst holderOf(PSSActionInst sub) {
		PSSActionInst handle = sub.getTraversedHandle();
		if (handle == null || !(sub.getParent() instanceof PSSActionInst))
			return null;
		PSSActionInst holder = (PSSActionInst) sub.getParent();
		return holder.getTypeDecl() instanceof PSSActionModel ? holder : null;
	}

	/** The member constraints of the type of holder that are taken to the traversal sub. */
	private static List<PSSConstraint> constraintsOn(PSSActionInst holder, PSSActionInst sub) {
		List<PSSConstraint> res = new ArrayList<>();
		PSSConstraintList list = ((PSSActionModel) holder.getTypeDecl()).getConstraint();
		String name = sub.getTraversedHandle().getId();
		for (int i = 0; i < list.size(); i++) {
			if (name.equals(handleOf(holder, list.get(i))))
				res.add(list.get(i));
		}
		return res;
	}

	/**
	 * A random field of the holder that c, a constraint of addTo evaluated in item, reads,
	 * or null when c is no such constraint or reads no such field. The field keeps the
	 * value the solve of the holder drew before sub is traversed, where Section 13.4.9
	 * would have that solve take c into account.
	 *
	 * @param c    a constraint of the solve of sub
	 * @param item the instance c is evaluated in
	 * @param sub  the action whose context is chosen
	 * @return the field, or null
	 */
	public static PSSInst heldRandom(PSSConstraint c, PSSInst item, PSSActionInst sub) {
		if (c == null || !c.heads().containsValue(Boolean.TRUE))
			return null;
		PSSActionInst holder = holderOf(sub);
		if (holder == null || item != holder || !constraintsOn(holder, sub).contains(c))
			return null;
		String handle = sub.getTraversedHandle().getId();
		for (String name : c.heads().keySet()) {
			if (name.equals(handle))
				continue;
			for (PSSInst child : holder.getInsts()) {
				if (name.equals(child.getId()) && !(child instanceof PSSActionInst) && child.isRandomable())
					return child;
			}
		}
		return null;
	}

	/**
	 * The [UNSUPPORTED] error of c, a constraint of addTo that no context of sub satisfies
	 * with the value of field, a random field of the holder that c reads (see heldRandom).
	 *
	 * @param c     the constraint
	 * @param field the field
	 * @param sub   the action whose context is chosen
	 * @return the error
	 */
	public static PSSException heldRandomError(PSSConstraint c, PSSInst field, PSSActionInst sub) {
		PSSActionInst holder = holderOf(sub);
		String handle = sub.getTraversedHandle().getId();
		return (PSSException) PSSException.error("UNSUPPORTED", c.where() + PSSMessage.unsupported("member constraint of '"
				+ holder.getMessageId() + "' on the comp of action handle '" + handle + "' that reads the random field '"
				+ field.getMessageId() + "' of '" + holder.getMessageId() + "', which is solved before '" + handle
				+ "' is traversed (PSS 3.1 Sections 13.4.8, 13.4.9)", c.getText()), System.currentTimeMillis());
	}
}
