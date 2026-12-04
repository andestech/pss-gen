package pssgen.inst;

import pssgen.activity.PSSTraversalList;
import pssgen.model.PSSLexicalScope;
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

	/**
	 * the lexical scope of the code evaluated in this scope when its model is a package
	 * or the global package (see {@link PSSInst#lexicalScope}); null otherwise
	 */
	private transient PSSLexicalScope m_lexical;

	/**
	 * Sets the lexical scope that the code evaluated in this scope is written in.
	 *
	 * @param lex the package declaration statement or the global scope of the file
	 */
	public void setLexicalScope(PSSLexicalScope lex) {
		m_lexical = lex;
	}

	@Override
	protected PSSLexicalScope ownLexicalScope() {
		return m_lexical;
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

	/** the collection a foreach constraint iterates in this scope; null otherwise */
	private transient PSSInst m_iterated;

	/**
	 * Makes this the scope of one iteration of a foreach constraint over a collection.
	 *
	 * @param coll the collection instance, or null when the foreach names none
	 */
	public void setIterated(PSSInst coll) {
		m_iterated = coll;
	}

	/** The collection given to {@link #setIterated}, or null. */
	public PSSInst iterated() {
		return m_iterated;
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

	@Override
	public PSSTraversalList recordedTraversals() {
		return getParent().recordedTraversals();
	}

}
