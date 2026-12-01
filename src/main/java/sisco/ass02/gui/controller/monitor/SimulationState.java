package sisco.ass02.gui.controller.monitor;

/** Methods the simulation loop uses to synchronize itself with the controls above. */
public interface SimulationState {
    boolean isStopped();
    void waitIfSuspended() throws InterruptedException;
}
