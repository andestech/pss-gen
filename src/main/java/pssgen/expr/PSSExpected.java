package pssgen.expr;

import java.util.function.Supplier;

import pssgen.inst.PSSInst;
import pssgen.model.PSSEnumModel;
import pssgen.model.PSSLexicalScope;
import pssgen.model.PSSMapModel;
import pssgen.model.PSSModel;
import pssgen.util.PSSRun;

/**
 * PSS 3.1 Section 8.4.3: the context of an expression may give it an expected type, and
 * Section 18.3 a) searches a name whose expected type is an enum type among the items of
 * that type first. The model builder attaches the expected type to the operand where the
 * operand is built ({@link #attach}); name resolution (PSSMemberPathElemExpression) asks
 * it, so every evaluation and every solver path resolves the name to the same entity.
 */
public final class PSSExpected {

	private PSSExpected() {
	}

	/**
	 * The expected type of an expression where it is evaluated. It depends on the instance
	 * only, never on the path that reached the expression: one node is shared by inherited
	 * and extended constraints, by the rebuilt comparisons of a negation, and by the
	 * wrappers of a comparison.
	 */
	@FunctionalInterface
	public interface Type {
		/**
		 * @param scope the instance the expression is evaluated in
		 * @return the expected type, or null for none
		 */
		PSSModel at(PSSInst scope);
	}

	/**
	 * True while typeOf decides the type of an operand: name resolution then gives no name
	 * its expected type, so an operand typed through another operand never asks back.
	 * Evaluation is single-threaded.
	 */
	static boolean s_typing;

	/**
	 * Gives e the expected type t. A conditional passes it to its second and third
	 * operands, not to its condition; a value list literal gives each element the element
	 * type of t, and a map literal each key and value the key and value type of t; an open
	 * range list gives it to each bound. A bare name keeps it for its resolution. Any other
	 * expression gives its operands no expected type (Section 8.4.3).
	 *
	 * @param e an expression as written, or null
	 * @param t its expected type
	 */
	public static void attach(PSSExpression e, Type t) {
		if (e == null)
			return;
		Class<?> k = e.getClass();
		if (k == PSSConditionalExpression.class) {
			attach(((PSSConditionalExpression) e).m_then, t);
			attach(((PSSConditionalExpression) e).m_else, t);
		} else if (k == PSSAggregateExpression.class) {
			Type element = s -> PSSTyped.elementType(t.at(s));
			for (PSSExpression item : ((PSSAggregateExpression) e).getList())
				attach(item, element);
		} else if (k == PSSMapExpression.class) {
			((PSSMapExpression) e).expect(s -> mapOf(t.at(s)) == null ? null : mapOf(t.at(s)).getKeyType(),
					s -> mapOf(t.at(s)) == null ? null : mapOf(t.at(s)).getValueType());
		} else if (k == PSSOpenRangeListExpression.class) {
			for (PSSOpenRangeValueExpression item : ((PSSOpenRangeListExpression) e).getList()) {
				attach(item.m_begin, t);
				attach(item.m_end, t);
			}
		} else if (e instanceof PSSRefPathExpression) {
			if (e.bareName() != null)
				((PSSRefPathExpression) e).getRefPath().expect(t);
		} else if (k == PSSMemberPathElemExpression.class && e.bareName() != null) {
			((PSSMemberPathElemExpression) e).expect(t);
		}
	}

	/**
	 * The expected type that the expression src gives another operand where it is
	 * evaluated in scope: its type as declared, found through the declarations (see
	 * PSSExpression.expectedType). Nothing is evaluated: the static constants stay
	 * unevaluated, and a lookup is a probe, which references no enum item (Section 18.2
	 * c)).
	 *
	 * @param src   an operand as written
	 * @param scope the instance it is evaluated in, or null
	 * @return the type, or null when src has none
	 */
	public static PSSModel typeOf(PSSExpression src, PSSInst scope) {
		if (scope == null)
			return null;
		boolean outer = s_typing;
		s_typing = true;
		try {
			PSSRun run = scope.runOrNull();
			Supplier<PSSModel> lookup = () -> PSSDeclaredTypes.lookup(() -> src.expectedType(scope));
			return run == null ? lookup.get() : run.probing(lookup);
		} finally {
			s_typing = outer;
		}
	}

	/**
	 * The expected type that a bare name written in the type or package scope gives
	 * another operand where it names no field: the type of the static constant or enum
	 * item it names, found from scope outward with the imports in effect in lex, as
	 * PSSInst.findStaticInst finds it (PSS 3.1 Section 18.3). Nothing is evaluated.
	 *
	 * @param scope the type or package the name is written in
	 * @param id    the name
	 * @param lex   the lexical scope the name is written in
	 * @return the type, or null when the name names no constant or item
	 */
	public static PSSModel staticType(PSSModel scope, String id, PSSLexicalScope lex) {
		return PSSDeclaredTypes.lookup(() -> {
			for (PSSModel m = scope; m != null; m = m.getParent()) {
				PSSInst inst = m.findStaticInst(id, null, lex);
				if (inst != null)
					return PSSDeclaredTypes.expected(inst);
			}
			return null;
		});
	}

	/**
	 * As staticType, for a name that the type or package decl qualifies, as in p::id:
	 * the static constant or enum item that decl declares (PSSModel.findMemberStatic).
	 *
	 * @param decl the type or package that qualifies the name
	 * @param id   the name
	 * @return the type, or null when decl declares no such constant or item
	 */
	public static PSSModel memberStaticType(PSSModel decl, String id) {
		return PSSDeclaredTypes.lookup(() -> PSSDeclaredTypes.expected(decl.findMemberStatic(id, null)));
	}

	/**
	 * The type of the iterator of a foreach over a collection of type t: the element type
	 * of a list, array or set, the value type of a map (PSS 3.1 Section 20.7.8).
	 *
	 * @param t the type of the collection, or null
	 * @return the type, or null when t is no collection type
	 */
	public static PSSModel iteratorType(PSSModel t) {
		PSSMapModel m = mapOf(t);
		return m != null ? m.getValueType() : PSSTyped.elementType(t);
	}

	/**
	 * The type of the index of a foreach over a map of type t: its key type. The index of
	 * a list or array, an int, gives no enum type and is not typed here.
	 *
	 * @param t the type of the collection, or null
	 * @return the type, or null when t is no map type
	 */
	public static PSSModel indexType(PSSModel t) {
		PSSMapModel m = mapOf(t);
		return m == null ? null : m.getKeyType();
	}

	/**
	 * The enum type of the iterator of a foreach over a collection of type t (see
	 * iteratorType).
	 *
	 * @param t the type of the collection, or null
	 * @return the enum type, or null when the elements are of no enum type
	 */
	public static PSSEnumModel iteratorEnum(PSSModel t) {
		return enumOf(iteratorType(t));
	}

	/**
	 * The enum type of the index of a foreach over a collection of type t (see indexType).
	 *
	 * @param t the type of the collection, or null
	 * @return the enum type, or null when the index is of no enum type
	 */
	public static PSSEnumModel indexEnum(PSSModel t) {
		return enumOf(indexType(t));
	}

	/**
	 * The type of the result of the built-in method name, called without arguments, of a
	 * value of type owner, where the method returns a collection: to_list(), to_set(),
	 * keys() and values() (PSS 3.1 Section 7.9, PSSDeclaredTypes.collection).
	 *
	 * @param owner the type of the value, or null
	 * @param name  the method
	 * @return the type, or null for any other method or type
	 */
	public static PSSModel methodType(PSSModel owner, String name) {
		owner = PSSDeclaredTypes.declared(owner);
		return owner == null ? null : PSSDeclaredTypes.collection(owner, name);
	}

	/**
	 * The declared type of the collection coll that a foreach iterates where it is
	 * evaluated in scope, found as typeOf finds the type of an operand.
	 *
	 * @param coll  the collection expression
	 * @param scope the instance the foreach is evaluated in
	 * @return the type, or null when it is not found
	 */
	public static PSSModel collectionType(PSSExpression coll, PSSInst scope) {
		return PSSDeclaredTypes.declared(typeOf(coll, scope));
	}

	/**
	 * The enum type that t is, a named type resolved.
	 *
	 * @param t a type, or null
	 * @return the enum type, or null when t is none
	 */
	public static PSSEnumModel enumOf(PSSModel t) {
		t = PSSTyped.resolved(t);
		return t instanceof PSSEnumModel ? (PSSEnumModel) t : null;
	}

	/**
	 * The element type of a list, array or set type t, a named type resolved.
	 *
	 * @param t a type, or null
	 * @return the element type, or null when t is no such type
	 */
	public static PSSModel elementType(PSSModel t) {
		return PSSTyped.elementType(t);
	}

	/**
	 * The map type that t is, a named type resolved.
	 *
	 * @param t a type, or null
	 * @return the map type, or null when t is none
	 */
	public static PSSMapModel mapOf(PSSModel t) {
		t = PSSTyped.resolved(t);
		return t instanceof PSSMapModel ? (PSSMapModel) t : null;
	}
}
