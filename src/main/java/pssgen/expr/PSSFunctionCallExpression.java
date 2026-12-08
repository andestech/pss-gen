package pssgen.expr;

import java.util.List;
import java.util.ArrayList;

import pssgen.inst.PSSInst;
import pssgen.inst.PSSScope;
import pssgen.model.PSSLexicalScope;
import pssgen.model.PSSModel;
import pssgen.util.PSSMessage;
import pssgen.value.PSSVal;

/**
 * This class models function call expressions.
 */
public class PSSFunctionCallExpression extends PSSExpression {

	/** a function call expression */
	PSSMemberPathElemExpression m_path;

	/** the qualifying package, or null */
	private String m_package;

	/**
	 * Constructs a function call expression.
	 *
	 * @param path    a path to an instance
	 * @param id      a method name of the instance
	 * @param args    the arguments for the method call
	 * @param context where the call is written
	 */
	public PSSFunctionCallExpression(PSSMemberPathElemExpression path, String id, List<PSSExpression> args,
			PSSScope.Context context) {
		m_path = new PSSMemberPathElemExpression(id, args, null, context);
		if (path != null) {
			path.appendLeaf(m_path);
			m_path = path;
		}
	}


	/**
	 * Records the lexical scope the call is written in on each element of its path that
	 * has none yet.
	 *
	 * @param lex the package declaration statement or the global scope of the file
	 */
	public void setLexical(PSSLexicalScope lex) {
		for (PSSMemberPathElemExpression e = m_path; e != null; e = e.getChild())
			if (e.lexicalAt(null) == null)
				e.setLexical(lex);
	}

	/**
	 * Records the source of the call, for the message of a method that PSSGen does not
	 * implement.
	 *
	 * @param where the location of the call, as "file:line:col: ", or empty
	 * @param text  the text of the call, without white space
	 */
	public void setSource(String where, String text) {
		PSSMemberPathElemExpression leaf = m_path;
		while (leaf.getChild() != null)
			leaf = leaf.getChild();
		leaf.setSource(where, text);
	}

	/**
	 * Records the type or package whose body the call is written in, which an unqualified
	 * call is looked up from (PSS 3.1 Section 18.3).
	 *
	 * @param accessor the type or package
	 */
	public void setAccessor(PSSModel accessor) {
		PSSMemberPathElemExpression leaf = m_path;
		while (leaf.getChild() != null)
			leaf = leaf.getChild();
		leaf.setAccessor(accessor);
	}

	/**
	 * Records the location of the call, for the messages about its parameters and its
	 * returned value.
	 *
	 * @param where the location of the call, as "file:line:col: ", or empty
	 */
	public void setCallSite(String where) {
		PSSMemberPathElemExpression leaf = m_path;
		while (leaf.getChild() != null)
			leaf = leaf.getChild();
		leaf.setCallSite(where);
	}

	/**
	 * Sets the package that qualifies the call, as in {@code p::f()}.
	 *
	 * @param pkg the qualifying type identifiers joined by {@code ::}
	 */
	public void setPackage(String pkg) {
		m_package = pkg;
		if (pkg != null)
			m_path.setQualified();
	}

	/** The namespace model of the qualifier (see PSSModel.findQualifier). */
	private PSSModel findPackage(PSSInst var) {
		// In an in-line constraint or an action initializer the call is written in the
		// traversing action, whose scopes the qualifier is resolved in (PSS 3.1 Section
		// 13.1.4).
		PSSModel scope = PSSScope.staticScope(var, m_path.getContext()).scopeModel();
		PSSModel m = scope == null ? null : scope.findQualifier(m_package, m_path.lexicalAt(var));
		if (m == null) {
			PSSMemberPathElemExpression leaf = m_path;
			while (leaf.getChild() != null)
				leaf = leaf.getChild();
			PSSMessage.Error("PSS 3.1 Section 18.3", leaf.callSite() + "Function " + getText() + " is not defined.");
		}
		return m;
	}

	@Override
	public PSSVal eval(PSSInst var) {
		if (m_package == null)
			return m_path.eval(var);
		return m_path.eval(findPackage(var), var);
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		if (m_package == null)
			ret.addAll(m_path.getInsts(var));
		else
			ret.add(m_path.getInst(findPackage(var), var));
		return ret;
	}

	@Override
	public String getText() {
		return (m_package == null ? "" : m_package.endsWith("::") ? m_package : m_package + "::") + m_path.getText();
	}

	@Override
	public String toString() {
		return getText();
	}

	/**
	 * PSS 3.1 Table 21: the return type of the function the call names (see
	 * PSSMemberPathElemExpression.declaredType); NONE for a null scope.
	 */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		return PSSExprType.forModel(declaredType(scope));
	}

	/** The value of the call converted to p as an operand of its return type. */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		return PSSTyped.convert(eval(scope), selfType(scope), p);
	}

	/**
	 * The declared type of the value of the call. The package is found as eval finds it;
	 * a package that is not found gives null.
	 */
	@Override
	PSSModel declaredType(PSSInst scope) {
		return declaredType(scope, false);
	}

	/** The expected type the call gives another operand (PSS 3.1 Section 8.4.3). */
	@Override
	PSSModel expectedType(PSSInst scope) {
		return declaredType(scope, true);
	}

	/** As declaredType(scope); with expected, as expectedType(scope). */
	private PSSModel declaredType(PSSInst scope, boolean expected) {
		if (scope == null)
			return null;
		if (m_package == null)
			return m_path.declaredType(null, scope, expected);
		if (scope.scopeModel() == null)
			return null;
		PSSModel pkg;
		try {
			pkg = pssgen.inst.PSSStaticConstInst.unevaluated(() -> findPackage(scope));
		} catch (pssgen.util.PSSException e) {
			return null;
		}
		return pkg == null ? null : m_path.declaredType(pkg, scope, expected);
	}
}
