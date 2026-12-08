package pssgen.expr;

import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.LinkedHashMap;

import pssgen.inst.PSSInst;
import pssgen.model.PSSModel;
import pssgen.value.PSSMapVal;
import pssgen.value.PSSVal;

/**
 * {@PSSMapExpression} denotes map literals.
 */
public class PSSMapExpression extends PSSExpression {

	/**
	 * the items in source order: of two items with one key, the later one gives the value
	 * (PSS 3.1 Section 4.8.3)
	 */
	private Map<PSSExpression, PSSExpression> map = new LinkedHashMap<PSSExpression, PSSExpression>();

	public PSSMapExpression() {
	}

	@Override
	public boolean isRandomable (PSSInst var) {
		return false;
	}

	/**
	 * Inserts a key-value pair to this map literal.
	 *
	 * @param key a key
	 * @param val a value associated with the key
	 */
	public void add(PSSExpression key, PSSExpression val) {
		map.put(key, val);
	}

	/**
	 * Gives each key the expected type key and each value the expected type value (PSS 3.1
	 * Section 8.4.3, see PSSExpected.attach).
	 */
	void expect(PSSExpected.Type key, PSSExpected.Type value) {
		for (Map.Entry<PSSExpression, PSSExpression> e : map.entrySet()) {
			PSSExpected.attach(e.getKey(), key);
			PSSExpected.attach(e.getValue(), value);
		}
	}

	@Override
	public PSSMapVal eval(PSSInst var) {
		PSSMapVal res = new PSSMapVal(null);
		for (PSSExpression k : map.keySet()) {
			PSSExpression v = map.get(k);
			PSSVal key = k.eval(var);
			PSSVal val = v.eval(var);
			res.insert(key, val);
		}
		return res;
	}

	/**
	 * The map literal without a context type (PSS 3.1 Section 4.8.3): each key, then its
	 * value, as a self-determined expression, in source order. p is not used: the
	 * selfType of a literal is NONE.
	 */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		PSSMapVal res = new PSSMapVal(null);
		for (Map.Entry<PSSExpression, PSSExpression> e : map.entrySet()) {
			PSSVal key = PSSTyped.value(e.getKey(), scope);
			PSSVal val = PSSTyped.value(e.getValue(), scope);
			res.insert(key, val);
		}
		return res;
	}

	/**
	 * The map literal with the context type map of key to value (PSS 3.1 Sections 4.8.3,
	 * 8.7.2): each key, then its value, in source order, as the source of an assignment
	 * to a key of type key and to a value of type value. The values are not converted to
	 * those types: the store does that.
	 */
	public PSSMapVal evalAt(PSSInst scope, PSSModel key, PSSModel value) {
		PSSMapVal res = new PSSMapVal(null);
		for (Map.Entry<PSSExpression, PSSExpression> e : map.entrySet()) {
			PSSVal k = PSSTyped.assign(e.getKey(), scope, key);
			PSSVal v = PSSTyped.assign(e.getValue(), scope, value);
			res.insert(k, v);
		}
		return res;
	}

	@Override
	public String getText() {
		List<String> strs = new ArrayList<String>();
		for (PSSExpression k : map.keySet()) {
			PSSExpression v = map.get(k);
			strs.add(k.getText() + ": " + v.getText());
		}
		return "{ " + String.join(", ", strs) + " }";
	}

}
