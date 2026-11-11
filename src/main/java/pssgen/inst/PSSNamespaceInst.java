package pssgen.inst;

import pssgen.model.PSSModel;

/**
 * This class is used to create a new namespace.
 */
public class PSSNamespaceInst extends PSSInst implements PSSIScope {

	public PSSNamespaceInst(String id) {
		super(id, "", false);
	}

	/**
	 * Constructs the scope of a block whose model tells what it is, e.g. the exec kind
	 * of an exec block.
	 *
	 * @param id         the name of the scope
	 * @param type_decl  the model of the block
	 */
	public PSSNamespaceInst(String id, PSSModel type_decl) {
		super(id, "", type_decl, false);
	}

	/** the declaration of the static constant whose initializer this scope evaluates; null otherwise */
	private String m_const_decl;

	/**
	 * Makes this the scope in which the initializer of a static constant is evaluated.
	 *
	 * @param decl the constant's declaration as written, e.g. "K = mk(3)"
	 */
	public void setConstDecl(String decl) {
		m_const_decl = decl;
	}

	/** The declaration given to {@link #setConstDecl}, or null. */
	public String getConstDecl() {
		return m_const_decl;
	}

	@Override
	public void addTraversal(PSSActionInst t) {
		getParent().addTraversal(t);
	}

	@Override
	public void addSequentialTraversal(PSSActionInst t) {
		getParent().addSequentialTraversal(t);
	}

	@Override
	public void flushTraversals() {
		getParent().flushTraversals();
	}

}
