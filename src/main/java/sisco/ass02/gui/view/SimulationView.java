package sisco.ass02.gui.view;

import sisco.ass02.model.Body;

import java.util.List;

public interface SimulationView {

    void display(List<Body> bodies, double vt, long iter);
}
