package sisco.ass02.gui.controller;

import sisco.ass02.config.SimulationConfig;
import sisco.ass02.gui.controller.monitor.SimulationState;
import sisco.ass02.gui.view.SimulationView;
import sisco.ass02.model.Model;
import sisco.ass02.gui.controller.agents.MainAgent;

public class Controller {
    public Controller(Model model, SimulationConfig config, SimulationView view, SimulationState monitor) {
        new MainAgent(model, config, view, monitor).start();
    }
}
