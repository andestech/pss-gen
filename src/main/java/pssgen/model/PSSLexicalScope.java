package pssgen.model;

/**
 * A lexical scope whose import statements apply to the names written in it and in its
 * sub-scopes only (PSS 3.1 Section 18.1.3): the global scope of one source file, or one
 * package declaration statement. The global package and a package are each declared
 * by several such scopes, in one file or in several, and the members of all of them
 * make up the namespace, while an import of one of them applies in that one only.
 * A component is declared by one statement, so its imports need no scope of their own.
 */
public final class PSSLexicalScope {

	/** the global package or the package this scope declares members of */
	private final PSSModel m_owner;

	/** the scope this one is written in; null for the global scope of a file */
	private final PSSLexicalScope m_outer;

	/**
	 * Constructs a lexical scope.
	 *
	 * @param owner the global package, for the global scope of a file, or the package a
	 *              package declaration statement declares; for {@code package a::b} it
	 *              is b
	 * @param outer the scope the statement is written in; null for a file
	 */
	public PSSLexicalScope(PSSModel owner, PSSLexicalScope outer) {
		m_owner = owner;
		m_outer = outer;
	}

	/** @return the global package or the package whose members this scope declares */
	public PSSModel owner() {
		return m_owner;
	}

	/** @return the scope this one is written in; null for the global scope of a file */
	public PSSLexicalScope outer() {
		return m_outer;
	}
}
