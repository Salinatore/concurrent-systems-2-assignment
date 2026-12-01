package sisco.ass02.gui.controller.monitor;

public class SimulationMonitor implements SimulationCommands, SimulationState {

    private enum State {
        RUNNING,
        SUSPENDED,
        STOPPED
    }

    private State state = State.RUNNING;
    private boolean canDoNextStep = false;

    public synchronized void pause() {
        state = State.SUSPENDED;
    }

    public synchronized void resume() {
        state = State.RUNNING;
        notifyAll();
    }

    public synchronized void stop() {
        state = State.STOPPED;
        notifyAll();
    }

    /** Lets the simulation perform exactly one more step while suspended. */
    public synchronized void doStep() {
        canDoNextStep = true;
        notifyAll();
    }

    public synchronized boolean isStopped() {
        return state == State.STOPPED;
    }

    /** Call this inside the simulation loop before each step. */
    public synchronized void waitIfSuspended() throws InterruptedException {
        while (state == State.SUSPENDED && !canDoNextStep) {
            wait();
        }
        canDoNextStep = false;
    }
}