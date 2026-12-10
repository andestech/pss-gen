package pssgen.inst;

import java.util.*;

import pssgen.model.PSSLexicalScope;
import pssgen.model.PSSModel;
import pssgen.model.PSSStructKind;
import pssgen.model.PSSStructModel;
import pssgen.util.PSSMessage;

public class PSSFlowRefInst extends PSSInst {
	private PSSInst m_var;
	private boolean m_output;
	/** "file:line:col: " of the declaration, or "" */
	private String m_where = "";
	/** the declaration as written, or null */
	private String m_text;
	/** "file:line:col: " of the bind statement that bound this reference, or null for none */
	private String m_bind_where;
	/** the bind statement that bound this reference, as written */
	private String m_bind_text;
	/** whether a bind statement names this reference (see PSSFlowJoin.decidesInputs) */
	private boolean m_named_by_bind;

	public PSSFlowRefInst(String id, String type, PSSModel type_decl, boolean output) {
		super(id, type, type_decl, false);
		m_var = null;
		m_output = output;
	}
	/**
	 * Makes this reference refer to inst, a flow object, and keeps the record of the
	 * references of the object it referred to before and of inst.
	 *
	 * @param inst the flow object, or null to unbind
	 */
	public void bind(PSSInst inst) {
		if (m_var instanceof PSSStructInst)
			((PSSStructInst) m_var).removeReference(this);
		m_var = inst;
		if (inst instanceof PSSStructInst)
			((PSSStructInst) inst).addReference(this);
	}
	public PSSModel getTypeModel() {
		return getTypeDecl();
	}

	/**
	 * Records the declaration of this reference.
	 *
	 * @param where "file:line:col: " of the declaration, or ""
	 * @param text  the declaration as written, or null
	 */
	public void setSource(String where, String text) {
		m_where = where;
		m_text = text;
	}

	/** @return "file:line:col: " of the declaration of this reference, or "" */
	public String getDeclWhere() {
		return m_where;
	}

	/** @return the declaration of this reference as written, or null */
	public String getDeclText() {
		return m_text;
	}
	public boolean isOutput() {
		return m_output;
	}

	/**
	 * Records the bind statement that bound this reference to its object, with which a
	 * contradiction between this reference and one bound before it is reported.
	 *
	 * @param where "file:line:col: " of the statement, or ""
	 * @param text  the statement as written, or null
	 */
	public void setBindSource(String where, String text) {
		m_bind_where = where;
		m_bind_text = text;
	}

	/** @return "file:line:col: " of the bind statement that bound this reference, or null for none */
	public String getBindWhere() {
		return m_bind_where;
	}

	/** @return the bind statement that bound this reference, as written, or null */
	public String getBindText() {
		return m_bind_text;
	}

	/** Records that a bind statement names this reference, or the same reference of another traversal of its handle. */
	public void setNamedByBind() {
		m_named_by_bind = true;
	}

	/** @return whether a bind statement names this reference (see setNamedByBind) */
	public boolean isNamedByBind() {
		return m_named_by_bind;
	}

	/**
	 * Stops with [UNSUPPORTED] when this reference is to a stream or a state object: the
	 * flow rules of PSS 3.1 Sections 9.3.2 and 9.3.3 (one producer and one consumer that
	 * run in parallel; one state object at a time in a pool) are not implemented, and a
	 * reference to one would be handled as a buffer.
	 */
	public void rejectUnsupportedKind() {
		PSSModel type = getTypeModel();
		if (!(type instanceof PSSStructModel))
			return;
		PSSStructKind kind = ((PSSStructModel) type).getStructKind();
		if (kind == PSSStructKind.STREAM)
			PSSMessage.Error("UNSUPPORTED", m_where
				+ PSSMessage.unsupported("stream flow object reference (PSS 3.1 Section 9.3.2)", m_text));
		else if (kind == PSSStructKind.STATE)
			PSSMessage.Error("UNSUPPORTED", m_where
				+ PSSMessage.unsupported("state flow object reference (PSS 3.1 Section 9.3.3)", m_text));
	}

	@Override
	public PSSInst findInstanceUnder(String hierarchy_id) {
		if (m_var == null) {
			PSSMessage.Error("REF", "'" + getHierarchyId() + "' is not bound");
		}
		return m_var.findInstanceUnder(hierarchy_id);
	}

	@Override
	public PSSInst findInstance(String hierarchy_id, PSSScope.Context context, PSSLexicalScope lex) {
		if (m_var == null) {
			PSSMessage.Error("REF", "'" + getHierarchyId() + "' is not bound");
		}
		return m_var.findInstance(hierarchy_id, context, lex);
	}

	@Override
	public String hiddenByTraversal(String id, PSSScope.Context context) {
		return m_var == null ? null : m_var.hiddenByTraversal(id, context);
	}

	public boolean isBound() {
		return m_var != null;
	}

	public void randomize() {
		if (m_var == null) {
			PSSMessage.Error("REF", "'" + getHierarchyId() + "' is not bound");
		}
		if (m_fixed)
			return;
		m_var.randomize();
	}

	/**
	 * whether this input reads the values of an object that a completed action output,
	 * unchanged: its action does not randomize the object again
	 */
	private boolean m_fixed;

	/**
	 * Makes this input read the values of its object unchanged, or randomize them with
	 * its action again (see isFixed).
	 *
	 * @param fixed whether the values are read unchanged
	 */
	public void setFixed(boolean fixed) {
		m_fixed = fixed;
	}

	/** @return whether this input reads the values of its object unchanged */
	public boolean isFixed() {
		return m_fixed;
	}

	public void dump(String indent) {
		if (m_var != null) {
			m_var.dump(indent);
		}
		else {
			System.out.println(indent + getId() + " <" + getType() + ">");
		}
	}

	public final PSSInst getVar() {
		return m_var;
	}

	/** what an error is about once it names the expression that reads a reference as a value */
	private static final Object AS_VALUE = new Object();
	/** what an error is about once it names the comparison that reads a reference as a value */
	private static final Object COMPARED = new Object();

	/**
	 * PSS 3.1 Section 8.5.3: a reference compares as the entity it refers to, not as a
	 * value, and PSSGen implements only an equality constraint between two references,
	 * which binds them instead of being solved. Every other read of a reference as a value
	 * stops; the path expression that reads it and the comparison that holds it give the
	 * location and the text.
	 */
	@Override
	public pssgen.value.PSSVal toVal() {
		try {
			PSSMessage.Error("UNSUPPORTED", PSSMessage.unsupported(
				"flow object reference used as a value (PSS 3.1 Section 8.5.3)", getHierarchyId()));
		} catch (pssgen.util.PSSException e) {
			throw e.withSubject(this);
		}
		return null;
	}

	/**
	 * The error for e when toVal raised it and no path expression has named it yet, or
	 * null.
	 *
	 * @param e     an error raised while an expression is evaluated
	 * @param where "file:line:col: " of the path expression that read the reference, or ""
	 * @param text  that expression as written
	 * @return the error that names the expression, or null when e is another one
	 */
	public static RuntimeException usedAsValue(pssgen.util.PSSException e, String where, String text) {
		if (!(e.getSubject() instanceof PSSFlowRefInst))
			return null;
		return located(where + PSSMessage.unsupported("flow object reference used as a value (PSS 3.1 Section 8.5.3)",
			text), AS_VALUE);
	}

	/**
	 * @param e an error raised while an expression is evaluated
	 * @return whether e is the error of a reference read as a value that no comparison
	 *         has named yet
	 */
	public static boolean readAsValue(pssgen.util.PSSException e) {
		return e.getSubject() instanceof PSSFlowRefInst || e.getSubject() == AS_VALUE;
	}

	/**
	 * The error for an equality or inequality that reads a reference as a value.
	 *
	 * @param where "file:line:col: " of the comparison, or ""
	 * @param text  the comparison as written
	 * @return the error
	 */
	public static RuntimeException compared(String where, String text) {
		return located(where + PSSMessage.unsupported("flow object reference comparison (PSS 3.1 Section 8.5.3)",
			text), COMPARED);
	}

	private static RuntimeException located(String text, Object subject) {
		try {
			PSSMessage.Error("UNSUPPORTED", text);
		} catch (pssgen.util.PSSException e) {
			return e.withSubject(subject);
		}
		return null;
	}
}
