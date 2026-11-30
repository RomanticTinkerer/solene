#!/usr/bin/env python3
"""
Train Solene on-device XGBoost models and export trees as JSON.

Exports a compact feature set that the app can fill from logged cycle data,
then dumps booster trees so the native app (`CyclePredictionEngine.kt`) and
the JS runtime (`lib/prediction`) can evaluate predictions fully on-device.

Every feature is built the way the app builds it at prediction time: from
past cycles only, never from the person's whole series.
"""

from __future__ import annotations

import json
import math
import os
from pathlib import Path

import numpy as np
import pandas as pd
import xgboost as xgb
from sklearn.metrics import mean_absolute_error, mean_squared_error
from sklearn.model_selection import GroupKFold

ROOT = Path(__file__).resolve().parent
OUT_DIR = ROOT / "exported_models"
APP_ASSETS = [
    ROOT.parent / "android" / "app" / "src" / "main" / "assets" / "models",
    ROOT.parent / "assets" / "models",
]

# Completed-cycle features only: opening-period days are incomplete on day 1,
# and optional profile/demographic fields are usually absent at prediction time.
FEATURE_COLUMNS = [
    "LengthofCycle",
    "MeanCycleLength",
    "MeanMensesLength",
    "MeanBleedingIntensity",
    "LengthofMenses",
    "TotalMensesScore",
]

# The app uses the cycle-length model below this many completed cycles, recentMedian from it on.
MIN_CYCLES_FOR_PERSONAL_MEAN = 3
TYPICAL_LUTEAL_LENGTH = 14
RECENT_HISTORY_WINDOW = 6
OUTLIER_MEDIAN_MULTIPLIER = 1.5

CLAMPS = {
    "Next_LengthofCycle": (18, 60),
    "Next_EstimatedDayofOvulation": (8, 40),
}

TARGETS = {
    "Next_LengthofCycle": "LengthofCycle",
    "Next_EstimatedDayofOvulation": "EstimatedDayofOvulation",
}


def load_frames() -> pd.DataFrame:
    """Load the original NFP charting study.

    `FedCycleData071012_deriv1.csv` and `_deriv2.csv` are the same 159
    clients with remapped IDs (`nfp8122_d1`, …) and nearly identical
    values. Concatenating them triples the sample without adding people,
    so they are left out of on-device training.
    """
    path = ROOT / "FedCycleData071012.csv"
    if not path.exists():
        raise SystemExit("FedCycleData071012.csv not found.")
    df = pd.read_csv(path)
    df = df.replace([" ", ""], np.nan)
    numeric = ["CycleNumber", "LengthofCycle", "EstimatedDayofOvulation", "LengthofMenses", "TotalMensesScore"]
    df[numeric] = df[numeric].apply(pd.to_numeric, errors="coerce")
    df = df.drop_duplicates(subset=["ClientID", "CycleNumber"], keep="first")
    df = df.sort_values(by=["ClientID", "CycleNumber"])
    return df.reset_index(drop=True)


def round_half_up(value: float) -> int:
    return int(math.floor(value + 0.5))


def recent_median(values: list[float]) -> float:
    """Port of CyclePredictionEngine's recentMedian (last 6, drop > 1.5x median)."""
    if not values:
        return float("nan")
    recent = values[-RECENT_HISTORY_WINDOW:]
    s = sorted(recent)
    mid = len(s) // 2
    med = float(s[mid]) if len(s) % 2 == 1 else (s[mid - 1] + s[mid]) / 2.0
    cutoff = med * OUTLIER_MEDIAN_MULTIPLIER
    filtered = [v for v in recent if v <= cutoff] or recent
    sf = sorted(filtered)
    fmid = len(sf) // 2
    fmed = float(sf[fmid]) if len(sf) % 2 == 1 else (sf[fmid - 1] + sf[fmid]) / 2.0
    return float(round_half_up(fmed))


def running_recent_median(series: pd.Series, groups: pd.Series) -> pd.Series:
    out = np.full(len(series), np.nan)
    for _, idx in series.groupby(groups, sort=False).groups.items():
        history: list[float] = []
        for pos in idx:
            val = series.iloc[pos]
            if pd.notna(val):
                history.append(float(val))
            out[pos] = recent_median(history)
    return pd.Series(out, index=series.index)


def training_rows(df: pd.DataFrame, source_col: str) -> pd.DataFrame:
    """One row per completed cycle: features known from completed cycles only, plus target."""
    by_person = df.groupby("ClientID")

    def running_mean(col: str) -> pd.Series:
        return by_person[col].transform(lambda s: s.expanding().mean())

    rows = pd.DataFrame({"ClientID": df["ClientID"]})
    rows["LengthofCycle"] = df["LengthofCycle"]
    rows["MeanCycleLength"] = running_mean("LengthofCycle")
    rows["LengthofMenses"] = df["LengthofMenses"]
    rows["TotalMensesScore"] = df["TotalMensesScore"]
    rows["MeanMensesLength"] = running_mean("LengthofMenses")
    rows["MeanBleedingIntensity"] = running_mean("TotalMensesScore")
    rows["CompletedCycles"] = by_person.cumcount() + 1
    rows["RecentMedianLength"] = running_recent_median(df["LengthofCycle"], df["ClientID"])
    rows["MeanOvulationDay"] = running_mean("EstimatedDayofOvulation")
    rows["RecentMedianOvulationDay"] = running_recent_median(df["EstimatedDayofOvulation"], df["ClientID"])
    rows["target"] = by_person[source_col].shift(-1)

    next_is_consecutive = by_person["CycleNumber"].shift(-1) == df["CycleNumber"] + 1
    usable = next_is_consecutive & rows["target"].notna() & rows["LengthofCycle"].notna()
    return rows.loc[usable].reset_index(drop=True)


def new_model() -> xgb.XGBRegressor:
    return xgb.XGBRegressor(
        n_estimators=80,
        max_depth=4,
        learning_rate=0.08,
        subsample=0.9,
        colsample_bytree=0.9,
        random_state=42,
        objective="reg:squarederror",
    )


def rmse(pred: np.ndarray, y: np.ndarray) -> float:
    ok = ~np.isnan(pred)
    return float(np.sqrt(mean_squared_error(y[ok], pred[ok])))


def mae(pred: np.ndarray, y: np.ndarray) -> float:
    ok = ~np.isnan(pred)
    return float(mean_absolute_error(y[ok], pred[ok]))


def clamp_and_round(pred: np.ndarray, low: int, high: int) -> np.ndarray:
    return np.array([float(round_half_up(min(high, max(low, float(v))))) for v in pred])


def parse_base_score(model: xgb.XGBRegressor) -> float:
    config = json.loads(model.get_booster().save_config())
    raw_base = config["learner"]["learner_model_param"]["base_score"]
    if isinstance(raw_base, str):
        parsed = json.loads(raw_base)
        return float(parsed[0] if isinstance(parsed, list) else parsed)
    return float(raw_base)


def walk_tree(node: dict, features: dict[str, float]) -> float:
    if "leaf" in node:
        return float(node["leaf"])
    value = features.get(node["split"], float("nan"))
    if value is None or (isinstance(value, float) and np.isnan(value)):
        next_id = node["missing"]
    elif float(value) < float(node["split_condition"]):
        next_id = node["yes"]
    else:
        next_id = node["no"]
    for child in node["children"]:
        if child["nodeid"] == next_id:
            return walk_tree(child, features)
    raise RuntimeError(f"Missing child node {next_id}")


def predict_from_dump(payload: dict, features: dict[str, float]) -> float:
    total = float(payload["base_score"])
    for tree in payload["trees"]:
        total += walk_tree(tree, features)
    return total


def export_booster(
    model: xgb.XGBRegressor,
    feature_names: list[str],
    path: Path,
    sample_row: pd.Series,
) -> None:
    raw = model.get_booster().get_dump(dump_format="json")
    trees = [json.loads(tree) for tree in raw]
    payload = {
        "format": "solene-xgb-json-v1",
        "base_score": parse_base_score(model),
        "feature_names": feature_names,
        "trees": trees,
        "missing_value": None,
    }

    sample_features = {
        name: (float(sample_row[name]) if pd.notna(sample_row[name]) else float("nan"))
        for name in feature_names
    }
    native = float(model.predict(pd.DataFrame([sample_features]))[0])
    walked = predict_from_dump(payload, sample_features)
    if abs(native - walked) > 1e-4:
        raise SystemExit(
            f"Export verification failed for {path.name}: native={native} walked={walked}"
        )
    print(f"Verified dump walker matches native predict ({native:.6f})")

    path.write_text(json.dumps(payload))
    print(f"Wrote {path} ({path.stat().st_size} bytes, {len(trees)} trees)")


def oof_predictions(rows: pd.DataFrame) -> np.ndarray:
    """Out-of-fold predictions: every person is scored by a model that never saw them."""
    X, y = rows[FEATURE_COLUMNS], rows["target"].to_numpy()
    pred = np.zeros(len(y))
    for train_idx, test_idx in GroupKFold(n_splits=5).split(X, y, rows["ClientID"]):
        fold = new_model()
        fold.fit(X.iloc[train_idx], y[train_idx])
        pred[test_idx] = fold.predict(X.iloc[test_idx])
    return pred


def train_one(df: pd.DataFrame, next_target: str, source_col: str, cycle_length_oof: np.ndarray | None = None) -> np.ndarray:
    rows = training_rows(df, source_col)
    X, y = rows[FEATURE_COLUMNS], rows["target"].to_numpy()
    c_min, c_max = CLAMPS[next_target]
    raw_pred = oof_predictions(rows)
    pred = clamp_and_round(raw_pred, c_min, c_max)

    h1 = (rows["CompletedCycles"] == 1).to_numpy()
    h2 = (rows["CompletedCycles"] == 2).to_numpy()
    few = (rows["CompletedCycles"] < MIN_CYCLES_FOR_PERSONAL_MEAN).to_numpy()
    masks = {
        "all": np.ones(len(y), dtype=bool),
        "h1": h1,
        "h2": h2,
        f"under_{MIN_CYCLES_FOR_PERSONAL_MEAN}_cycles": few,
        f"{MIN_CYCLES_FOR_PERSONAL_MEAN}_plus_cycles": ~few,
    }

    mean_so_far = rows["MeanCycleLength"].to_numpy()
    recent_med = rows["RecentMedianLength"].to_numpy()
    if source_col == "LengthofCycle":
        baselines = {
            "recent_median": recent_med,
            "personal_mean": mean_so_far,
        }
    else:
        cl_min, cl_max = CLAMPS["Next_LengthofCycle"]
        luteal_recent = np.clip(recent_med - TYPICAL_LUTEAL_LENGTH, c_min, np.maximum(c_min, recent_med - 1))
        baselines = {
            "luteal_from_recent_median": luteal_recent,
            "luteal_estimate": mean_so_far - TYPICAL_LUTEAL_LENGTH,
            "measured_ovulation_median": rows["RecentMedianOvulationDay"].to_numpy(),
            "measured_ovulation_mean": rows["MeanOvulationDay"].to_numpy(),
        }
        if cycle_length_oof is not None:
            # Align cycle-length OOF predictions by ClientID + CompletedCycles.
            cl_rows = training_rows(df, "LengthofCycle")
            cl_map = {
                (cid, int(cc)): clamp_and_round(np.array([p]), cl_min, cl_max)[0]
                for cid, cc, p in zip(cl_rows["ClientID"], cl_rows["CompletedCycles"], cycle_length_oof)
            }
            pred_cl = np.array([cl_map[(cid, int(cc))] for cid, cc in zip(rows["ClientID"], rows["CompletedCycles"])])
            baselines["luteal_from_predicted_length"] = np.clip(pred_cl - TYPICAL_LUTEAL_LENGTH, c_min, np.maximum(c_min, pred_cl - 1))

    def score_dict(p: np.ndarray, metric_fn) -> dict[str, float]:
        return {k: metric_fn(p[m], y[m]) for k, m in masks.items()}

    model_rmse = score_dict(pred, rmse)
    model_mae = score_dict(pred, mae)
    baseline_rmse = {name: score_dict(p, rmse) for name, p in baselines.items()}
    baseline_mae = {name: score_dict(p, mae) for name, p in baselines.items()}

    print(f"\n=== {next_target} ===")
    print(f"{len(rows)} rows / {rows['ClientID'].nunique()} people, 5-fold by person (identical day 1 / day 10)")
    for name, rs, ms in [
        ("model", model_rmse, model_mae),
        *[(n, baseline_rmse[n], baseline_mae[n]) for n in baselines],
    ]:
        parts = "  ".join(f"{k}={ms[k]:.3f}/{rs[k]:.3f}" for k in ["h1", "h2", f"under_{MIN_CYCLES_FOR_PERSONAL_MEAN}_cycles", "all"])
        print(f"  {name:30} (MAE/RMSE) {parts}")

    model = new_model()
    model.fit(X, y)

    defaults = {
        name: (None if pd.isna(val) else float(val))
        for name, val in X.median(numeric_only=True).items()
    }

    stem = "cycle_length" if "LengthofCycle" in next_target else "ovulation_day"
    meta = {
        "target": next_target,
        "feature_names": FEATURE_COLUMNS,
        "feature_defaults": defaults,
        "metrics": {
            "rmse": model_rmse["all"],
            "mae": model_mae["all"],
            "by_history": model_rmse,
            "mae_by_history": model_mae,
            "baselines": baseline_rmse,
            "baseline_mae": baseline_mae,
            "rows": int(len(rows)),
            "clients": int(rows["ClientID"].nunique()),
            "split": "5-fold grouped by person",
            "dataset": "FedCycleData071012.csv",
        },
        "clamps": {"min": c_min, "max": c_max},
    }
    for out in [OUT_DIR, *APP_ASSETS]:
        if stem == "ovulation_day" and out == APP_ASSETS[0]:
            continue
        out.mkdir(parents=True, exist_ok=True)
        (out / f"{stem}_meta.json").write_text(json.dumps(meta, indent=2))
        export_booster(model, FEATURE_COLUMNS, out / f"{stem}.json", X.iloc[0])
    return raw_pred


def main() -> None:
    os.chdir(ROOT)
    df = load_frames()
    cl_oof = train_one(df, "Next_LengthofCycle", "LengthofCycle")
    train_one(df, "Next_EstimatedDayofOvulation", "EstimatedDayofOvulation", cycle_length_oof=cl_oof)
    print(f"\nModels written to {', '.join(str(p) for p in APP_ASSETS)}")
    print("Run make_reference_fixture.py to refresh the shared runtime test fixture.")


if __name__ == "__main__":
    main()
