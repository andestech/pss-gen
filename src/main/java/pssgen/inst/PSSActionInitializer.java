package pssgen.inst;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSRefPathExpression;
import pssgen.model.PSSActionModel;
import pssgen.model.PSSDataTypeModel;
import pssgen.model.PSSModel;
import pssgen.proc.PSSAssignProcStmt;
import pssgen.util.PSSException;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;

/**
 * One assignment of an action initializer list, '.f = e' (PSS 3.1 Section 11.3.1.2),
 * applied to the traversed action before its pre_solve: the left side names an attribute
 * of the traversed action, the right side is evaluated where the traversal is, with the
 * fields of the traversed action first (Section 11.3.1.1 d), 13.1.4).
 */
public class PSSActionInitializer {

	private final PSSRefPathExpression m_lhs;
	private final PSSExpression m_rhs;
	private final PSSAssignProcStmt m_assign;
	/** the location of the initializer as "file:line:col: " */
	private final String m_where;
	/** the initializer as written */
	private final String m_text;

	/**
	 * @param lhs   the left side, whose elements resolve in the traversed action
	 * @param rhs   the right side
	 * @param where the location as "file:line:col: "
	 * @param text  the initializer as written
	 */
	public PSSActionInitializer(PSSRefPathExpression lhs, PSSExpression rhs, String where, String text) {
		m_lhs = lhs;
		m_rhs = rhs;
		m_assign = new PSSAssignProcStmt(lhs, "=", rhs);
		m_where = where;
		m_text = text;
	}

	/**
	 * Assigns the value of the right side to the attribute of child the left side names.
	 *
	 * @param child the traversed action, before its pre_solve
	 */
	public void apply(PSSActionInst child) {
		PSSRun run = child.runOrNull();
		boolean site = run != null && run.warnsIntOverflow();
		if (site)
			run.enterSite(m_where);
		try {
			String type = typeName(child);
			PSSInst first = m_lhs.firstInstance(child);
			if (first == null)
				PSSMessage.Error("PSS 3.1 Section 11.3.1.2 (d)", "The left side of an initializer shall be an"
						+ " attribute of the traversed action type: '" + m_lhs.writtenText() + "' is not a field of '"
						+ type + "': '" + m_text + "'");
			if (first instanceof PSSComponentRefInst)
				PSSMessage.Error("PSS 3.1 Section 9.1.5", "The comp field is assigned as part of the solve and may"
						+ " not be assigned by the user: '" + m_text + "'");
			String handle = handleKind(child, first);
			if (handle != null)
				PSSMessage.Error("PSS 3.1 Section 11.3.1.2 (e)", "Only fields of '" + type + "' that pre_solve can"
						+ " access can be initialized: '" + first.getId() + "' is " + handle + " of '" + type
						+ "', a handle-type field that is null until the solve (PSS 3.1 Section 13.4.12): '" + m_text
						+ "'");
			PSSInst target = m_lhs.getInst(child);
			if (target instanceof PSSIScalarInst && target.isRandomable() && run != null)
				run.log().Warning("[PSS 3.1 Section 13.4.12] " + m_where + "The initializer '" + m_text
						+ "' writes the random field '" + m_lhs.writtenText() + "' of '" + type
						+ "'; the solve draws it again, so only pre_solve reads this value");
			m_assign.eval(child);
		} catch (PSSException e) {
			throw e.at(m_where);
		} finally {
			if (site)
				run.leaveSite();
		}
	}

	/**
	 * What kind of handle-type field of child first is, or null when it is none: an
	 * input, an output, an action handle or an array of action handles.
	 */
	private static String handleKind(PSSActionInst child, PSSInst first) {
		if (first.getParent() != child)
			return null;
		if (first instanceof PSSFlowRefInst)
			return ((PSSFlowRefInst) first).isOutput() ? "the output" : "the input";
		if (first instanceof PSSActionInst)
			return "an action handle";
		if (first instanceof PSSArrayInst) {
			PSSModel elem = ((PSSArrayInst) first).getElementTypeModel();
			if (elem instanceof PSSDataTypeModel)
				elem = ((PSSDataTypeModel) elem).resolve();
			if (elem instanceof PSSActionModel)
				return "an array of action handles";
		}
		return null;
	}

	private static String typeName(PSSInst inst) {
		return inst.getTypeModel() != null ? inst.getTypeModel().getId() : inst.getId();
	}

	/** @return the initializer as written */
	public String getText() {
		return m_text;
	}

	/** @return the right side */
	public PSSExpression getRhs() {
		return m_rhs;
	}

	/** @return the left side, the path of the attribute it initializes */
	public PSSRefPathExpression getLhs() {
		return m_lhs;
	}
}
