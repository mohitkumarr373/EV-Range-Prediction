# EV Arbitrage Router: Time-Dependent Multi-Objective Optimization

## 📌 Overview
This module introduces a highly advanced, time-dependent routing engine for Electric Vehicles (EVs). Standard navigation systems optimize solely for distance or time. However, with the advent of **Vehicle-to-Grid (V2G)** and **Grid-to-Vehicle (G2V)** technologies, EVs can act as mobile energy storage units, buying and selling electricity to the grid at dynamic, hourly rates.

This engine solves the **Time-Dependent Multi-Objective Routing (TD-MOR)** problem: finding the optimal path that balances travel latency with maximum energy arbitrage profit.

## ⚠️ The Problem Statement
An electric vehicle must navigate from a starting node (A) to a destination node (B) across a transit network. 

**The Constraints & Complexities:**
1. **Dynamic Battery Inventory:** The vehicle has a strict battery capacity ($C_{max}$). Every edge (road) traversed consumes a specific amount of battery capacity.
2. **Time-Varying Tariffs:** Each station on the graph has a 24-hour cyclic pricing schedule. The cost to buy (G2V) or sell (V2G) electricity depends entirely on the *exact hour* the vehicle arrives.
3. **Competing Objectives:** The fastest route is rarely the most profitable. Waiting at a station for electricity prices to drop (or sell prices to spike) increases travel time but yields higher financial returns. 

Standard shortest-path algorithms (like Dijkstra or A*) fail here because V2G sales introduce **negative edge weights** (profits), and collapsing time and money into a single metric destroys the ability to evaluate real-world trade-offs.

## 🧠 Algorithmic Approach: Martins' Algorithm (Pareto DP)
To solve this, we implemented a **Multi-Criteria Label-Setting Algorithm** (a generalization of shortest-path Dynamic Programming, heavily utilized in enterprise operations research). 

Instead of finding one "best" path, the algorithm computes a **Pareto-optimal frontier** of non-dominated outcomes.

### 1. State-Space Graph
The network is modeled as a Directed Acyclic Graph (DAG) where each state is tracked as a tuple: `(Station, BatteryLevel)`.

### 2. Multi-Objective Labeling
As the algorithm traverses the graph, it generates `Labels` at each state. Each label tracks competing metrics: `(ArrivalTime, AccumulatedProfit)`.
* **Charging Transition:** Increases battery, subtracts money based on the current hour's G2V rate, increases time.
* **Discharging Transition:** Decreases battery, adds money based on the current hour's V2G rate, increases time.
* **Travel Transition:** Decreases battery based on edge weight, increases time based on travel distance.

### 3. Dominance Pruning (Avoiding Exponential Explosion)
To keep the search space strictly polynomial, a new label is only preserved if it is **not strictly dominated** by an existing label. A label is pruned only if another route reaches the same station with the same battery level *faster* AND with *more profit*.

## 🚀 Key Features & Non-Intuitive Discoveries
Because the algorithm explores the entire Pareto frontier, it routinely discovers highly profitable, non-intuitive strategies that human dispatchers would miss.

**Example Scenario Discovery:**
* **The Fastest Route (90 min, $0 Profit):** `A → S1 → B`. A direct drive with no trading, as local prices remain flat.
* **The Arbitrage Route (120 min, $662 Profit):** `A → S2 → S3 → B`. 
  * *The Engine's Move:* The algorithm chooses to sell 25% of the battery at the starting node `A` *before the truck even departs*, dropping the battery to the bare minimum required to reach `S2`. 
  * *The Logic:* It realizes `S2` has a dirt-cheap buy window arriving exactly 65 minutes later, allowing it to refill cheaply and dump the energy at premium V2G rates at `S3`. This upfront battery sacrifice yields maximal downstream profit.

## 💻 Integration & Usage
Once the final Pareto frontier is generated at the destination node, the engine provides selection policies:
* `pickFastest(frontier)`: Prioritizes absolute minimum travel time.
* `pickMostProfitable(frontier)`: Prioritizes absolute maximum net profit.
* `pickByScore(frontier, valuePerMinute)`: A tunable heuristic (Profit - Time * Penalty) allowing dispatchers to weigh the exact monetary value of a minute saved.
