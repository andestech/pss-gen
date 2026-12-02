package pssgen.util;

import java.io.PrintStream;
import java.util.HashSet;
import java.util.Set;

/**
 * The PSS-INFO, PSS-WARNING and PSS-DEBUG messages of one run: their switches, the
 * stream they go to and the start time their elapsed-time prefix counts from.
 */
public final class PSSLog {
	private final PrintStream m_out;
	private long m_startTime;
	private boolean m_printInfoEn = false;	// Control of Info function
	private boolean m_printDebugEn = false;	// Control of Debug function
	private boolean m_printRandEn = false;	// Control of print random sequence
	private boolean m_warningsMuted = false;	// see muteWarnings
	private final Set<String> m_warned = new HashSet<String>();	// see WarningOnce

	public PSSLog(PrintStream out) {
		m_out = out;
	}

	/** Starts the elapsed time of the message prefixes, PSS-ERROR reports included. */
	public void start() {
		m_startTime = System.currentTimeMillis();
	}
	public long startTime() {
		return m_startTime;
	}
	public PrintStream out() {
		return m_out;
	}

	public void SetPrintInfoEn (boolean val) {
		m_printInfoEn = val;
	}
	public void SetPrintDebugEn (boolean val) {
		m_printDebugEn = val;
	}
	public void SetPrintRandEn (boolean val) {
		m_printRandEn = val;
	}

	public boolean isPrintDebugEn () {
		return m_printDebugEn;
	}
	public boolean isPrintRandEn () {
		return m_printRandEn;
	}

	public void Info(String msg){
		double elapsedSeconds = (System.currentTimeMillis() - m_startTime) / 1000.0;
		if (true == m_printInfoEn) m_out.printf("[%.3fs] PSS-INFO: %s\n", elapsedSeconds, msg);
	}
	/**
	 * Mutes or unmutes Warning, for an evaluation whose result only classifies a draw
	 * already rejected: its warnings would repeat those of the draws that reach it.
	 *
	 * @return whether Warning was muted before
	 */
	public boolean muteWarnings(boolean mute) {
		boolean was = m_warningsMuted;
		m_warningsMuted = mute;
		return was;
	}
	public void Warning(String msg){
		if (m_warningsMuted) return;
		double elapsedSeconds = (System.currentTimeMillis() - m_startTime) / 1000.0;
		m_out.printf("[%.3fs] PSS-WARNING: %s\n", elapsedSeconds, msg);
	}
	/**
	 * Warning(msg), unless this run has printed msg before: for a finding about the
	 * model as written, which every evaluation of the construct meets again.
	 */
	public void WarningOnce(String msg) {
		if (m_warningsMuted || !m_warned.add(msg)) return;
		Warning(msg);
	}
	/**
	 * Warning(msg), unless this run has printed a warning for key before: for a finding
	 * whose text holds a value that changes from one evaluation of the construct to the
	 * next.
	 */
	public void WarningOnce(String key, String msg) {
		if (m_warningsMuted || !m_warned.add(key)) return;
		Warning(msg);
	}
	public void Debug(String msg){
		double elapsedSeconds = (System.currentTimeMillis() - m_startTime) / 1000.0;
		if (true == m_printDebugEn) m_out.printf("[%.3fs] PSS-DEBUG: %s\n", elapsedSeconds, msg);
	}
}
