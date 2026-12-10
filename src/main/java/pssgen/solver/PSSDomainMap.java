package pssgen.solver;

import java.util.*;
import java.util.LinkedHashMap;

import pssgen.inst.PSSInst;
import pssgen.util.PSSLog;

public class PSSDomainMap {
	/** insertion-ordered, because PSSInst keys hash by identity (see PSSSolver) */
	private LinkedHashMap<PSSInst, PSSDomain> m_map;

	public PSSDomainMap() {
		m_map = new LinkedHashMap<PSSInst, PSSDomain>();
	}

	public LinkedHashMap<PSSInst, PSSDomain> getMap() {
		return m_map;
	}

	public void add(PSSInst id, PSSDomain domain) {
		m_map.put(id, domain);
	}

	public PSSDomainMap union(PSSDomainMap dom) {
		/** @brief union two domain maps
		 */
		PSSDomainMap result = new PSSDomainMap();

		LinkedHashMap<PSSInst, PSSDomain> dom_map = dom.getMap();

		for (PSSInst var0: m_map.keySet()) {
			PSSDomain dom0 = m_map.get(var0);
			for (PSSInst var1: dom_map.keySet()) {
				PSSDomain dom1 = dom_map.get(var1);
				if (var0 == var1) {
					dom0 = dom0.union(dom1);
				}
			}
			if (dom0 != null) {
				result.add(var0, dom0);
			}
		}
		for (PSSInst var0: dom_map.keySet()) {
			PSSDomain dom0 = dom_map.get(var0);
			for (PSSInst var1: m_map.keySet()) {
				PSSDomain dom1 = m_map.get(var1);
				if (var0 == var1) {
					dom0 = null;
				}
			}
			if (dom0 != null) {
				result.add(var0, dom0);
			}
		}

		return result;
	}
	/**
	 * Joins the domains of dom into this map: a variable of both maps takes the join of its
	 * domain here with its domain in dom and keeps its place, or leaves the map when that
	 * join is null; a variable of dom alone is added after the others, in the order of dom,
	 * unless its domain is null. The map is changed in place, so folding
	 * the domain maps of N constraints into one takes time linear in N.
	 *
	 * @param dom the domain map to join into this one
	 */
	public void joinIn(PSSDomainMap dom) {
		for (Map.Entry<PSSInst, PSSDomain> e : dom.m_map.entrySet()) {
			PSSInst var = e.getKey();
			if (m_map.containsKey(var)) {
				PSSDomain joined = m_map.get(var).join(e.getValue());
				if (joined != null)
					m_map.put(var, joined);
				else
					m_map.remove(var);
			} else if (e.getValue() != null) {
				m_map.put(var, e.getValue());
			}
		}
	}

	public void dump(String indent, PSSLog log) {
		for (PSSInst var : m_map.keySet()) {
			PSSDomain val = m_map.get(var);
			log.Debug(indent + var.getId() + ": " + val.getText());
		}
	}
}
