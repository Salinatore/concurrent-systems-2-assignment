package sisco.ass02.gui.controller.monitor;

/** Methods the view/GUI uses to drive the simulation. */
public interface SimulationCommands {
    void pause();
    void resume();
    void stop();
    void doStep();
}
