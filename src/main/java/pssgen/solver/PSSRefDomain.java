package pssgen.solver;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import pssgen.inst.PSSInst;
import pssgen.util.PSSRandom;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSRefVal;
import pssgen.value.PSSVal;

/**
 * A {@code PSSRefDomain} is a domain of references.
 * <p>
 * The references are keyed by the instance they refer to: two elements of component
 * arrays in different components have the same hierarchical id ("arr[0]", as an
 * element has no parent), and PSSInst compares by identity. The references keep the
 * order in which they are added, so a domain built from the candidates of a component
 * context (PSS 3.1 Section 11.3.1.1 f)) lists and draws them in declaration order, the
 * same on every JVM.
 */
public class PSSRefDomain extends PSSDomain {

    /** references, keyed by the instance referred to */
    Map<PSSInst, PSSRefVal> m_refs;

    /**
     * Constructs this empty domain.
     */
    public PSSRefDomain() {
        m_refs = new LinkedHashMap<PSSInst, PSSRefVal>();
    }

    /**
     * Adds a reference to this domain.
     *
     * @param ref a reference to be added
     */
    public void add(PSSRefVal ref) {
        m_refs.put(ref.getInst(), ref);
    }

    /**
     * Returns the reference to a specified instance.
     *
     * @param inst an instance
     * @return the reference to inst, or {@code null} if this domain holds none
     */
    public PSSRefVal get(PSSInst inst) {
        return m_refs.get(inst);
    }

    /**
     * Tells whether this domain holds a reference to a specified instance.
     *
     * @param inst an instance
     * @return true if it does
     */
    public boolean contains(PSSInst inst) {
        return m_refs.containsKey(inst);
    }

    @Override
    public boolean isEmpty() {
        return m_refs.isEmpty();
    }

    @Override
    public PSSRefVal random(PSSRandom random) {
        if (isEmpty())
            return null;

        return m_refs.values().toArray(new PSSRefVal[0])[random.nextInt(0, m_refs.size() - 1)];
    }

    @Override
    public PSSBoolVal InRange(PSSVal lhs) {
        if (lhs instanceof PSSRefVal) {
            PSSRefVal r = (PSSRefVal) lhs;
            return PSSBoolVal.valueOf(m_refs.containsKey(r.getInst()));
        }
        return PSSBoolVal.FALSE;
    }

    @Override
    public PSSRefDomain join(PSSDomain dom) {
        PSSRefDomain res = new PSSRefDomain();

        if (dom instanceof PSSRefDomain) {
            PSSRefDomain d = (PSSRefDomain) dom;
            for (Map.Entry<PSSInst, PSSRefVal> entry : m_refs.entrySet()) {
                PSSRefVal r = d.get(entry.getKey());
                if (r == null)
                    continue;
                if (entry.getValue().Equal(r).toBool())
                    res.add(r);
            }
        }

        return res;
    }

    @Override
    public PSSRefDomain union(PSSDomain dom) {
        PSSRefDomain res = new PSSRefDomain();

        res.m_refs.putAll(m_refs);

        if (dom instanceof PSSRefDomain) {
            PSSRefDomain d = (PSSRefDomain) dom;
            res.m_refs.putAll(d.m_refs);
        }

        return res;
    }

    @Override
    public PSSRefDomain reduceDomainEqual(PSSVal val) {
        PSSRefDomain res = new PSSRefDomain();
        if (val instanceof PSSRefVal) {
            PSSRefVal r = (PSSRefVal) val;
            PSSRefVal ref = m_refs.get(r.getInst());
            if (ref != null && ref.Equal(r).toBool()) {
                res.add(ref);
            }
        }
        return res;
    }

    @Override
    public PSSRefDomain reduceDomainNotEqual(PSSVal val) {
        PSSRefDomain res = new PSSRefDomain();
        if (val instanceof PSSRefVal) {
            PSSRefVal r = (PSSRefVal) val;
            for (PSSRefVal ref : m_refs.values()) {
                if (ref.NotEqual(r).toBool())
                    res.add(ref);
            }
        }
        return res;
    }

    /** The references to the instances that list names, in the order of this domain. */
    @Override
    public PSSRefDomain reduceDomainIn(List<PSSVal> list) {
        PSSRefDomain res = new PSSRefDomain();
        for (Map.Entry<PSSInst, PSSRefVal> entry : m_refs.entrySet()) {
            for (PSSVal val : list) {
                if (val instanceof PSSRefVal && ((PSSRefVal) val).getInst() == entry.getKey()) {
                    res.add(entry.getValue());
                    break;
                }
            }
        }
        return res;
    }

    /** The instance paths, as {@link PSSInst#componentPath()} gives them, in order. */
    @Override
    public String getText() {
        List<String> paths = new ArrayList<String>();
        for (PSSInst inst : m_refs.keySet())
            paths.add(inst == null ? "null" : inst.componentPath());
        return "{ " + String.join(", ", paths) + " }";
    }

    @Override
    public PSSRefDomain clone() {
        PSSRefDomain d = new PSSRefDomain();
        d.m_refs.putAll(m_refs);
        return d;
    }

    @Override
    public String toString() {
        return getText();
    }

}
