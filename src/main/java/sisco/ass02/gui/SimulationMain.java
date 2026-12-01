package sisco.ass02.gui;

import sisco.ass02.config.SimulationConfig;
import sisco.ass02.gui.view.SimulationViewImpl;
import sisco.ass02.gui.controller.Controller;
import sisco.ass02.model.Model;
import sisco.ass02.model.BodyFactory;

public class SimulationMain {

    static void main() {
        var config = SimulationConfig.defaults();
        var bodies = BodyFactory.threeBodies();
        var model = new Model(bodies);
        var view = new SimulationViewImpl(620, 620);

        new Controller(model, config, view);
    }
}
