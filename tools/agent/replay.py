"""Optional offline model. Times are centiseconds. No live queue or device access."""
import argparse
import json


def replay(phone_free, tablet_free, phone, switch, tablet):
    import simpy
    from ortools.sat.python import cp_model

    def simulate(pair):
        env = simpy.Environment()
        events = {}

        def run():
            yield env.timeout(max(phone_free, tablet_free) if pair else phone_free)
            events["phone"] = env.now
            yield env.timeout(phone + switch)
            yield env.timeout(max(0, tablet_free - env.now))
            events["tablet"] = env.now
            yield env.timeout(tablet)
            events["done"] = env.now

        env.process(run())
        env.run()
        return {key: value / 100 for key, value in events.items()}

    # Independent lower bound under the same fixed availability and ordered steps.
    horizon = max(phone_free, tablet_free) + phone + switch + tablet
    model = cp_model.CpModel()
    start = model.new_int_var(phone_free, horizon, "phone")
    second = model.new_int_var(tablet_free, horizon, "tablet")
    model.add(second >= start + phone + switch)
    model.minimize(second + tablet)
    solver = cp_model.CpSolver()
    solver.parameters.num_search_workers = 1
    if solver.solve(model) != cp_model.OPTIMAL:
        raise ValueError("No optimum")
    return dict(pair=simulate(True), ordered=simulate(False),
                optimalDone=solver.objective_value / 100)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    # Prior dual-device experiment: old release times and measured stage durations.
    for name, value in zip(("phone-free", "tablet-free", "phone", "switch", "tablet"),
                           (24918, 53799, 1395, 960, 1440)):
        parser.add_argument("--" + name, type=int, default=value)
    args = vars(parser.parse_args())
    if not all(0 <= v <= 8640000 for v in args.values()):
        parser.error("Use 0..8640000 centiseconds per interval")
    print(json.dumps(replay(**args)))
