package opt.Algorithm;

import opt.Common.*;

import java.util.*;
import java.util.stream.Collectors;

import static opt.Common.Parameter.alpha;
import static opt.Common.Parameter.beta;

public class HybridScheduler_v5_8 {

    public static List<ScheduleResult> scheduleDAG(DAGGraph graph, double capacity) {

        
        Map<String, Double> upwardRanks = computeUpwardRanks(graph);

        
        Map<String, DAGNode> uuidToNode = new HashMap<>();
        Map<String, List<DAGEdge>> succList = new HashMap<>();   
        Map<String, List<DAGEdge>> predList = new HashMap<>(); 
        Map<String, Integer> inDegree = new HashMap<>();

        
        for (DAGNode node : graph.nodes) {
            uuidToNode.put(node.uuid, node);
            succList.put(node.uuid, new ArrayList<>());
            predList.put(node.uuid, new ArrayList<>());
            inDegree.put(node.uuid, 0);
        }
        for (DAGEdge edge : graph.edges) {
            succList.get(edge.from).add(edge);
            predList.get(edge.to).add(edge);
            inDegree.put(edge.to, inDegree.get(edge.to) + 1);
        }

        
        

        
        Map<String, Integer> startTime = new HashMap<>();
        Map<String, Integer> finishTime = new HashMap<>();
        Map<String, Integer> availableTime = new HashMap<>(); 

        
        Set<String> types = new HashSet<>();
        for (DAGNode node : graph.nodes) {
            types.add(node.typename);
        }
        for (String type : types) {
            availableTime.put(type, 0);
        }

        
        Set<String> unscheduledNodes = new HashSet<>(uuidToNode.keySet());

        
        Map<String, Integer> currentInDegree = new HashMap<>(inDegree);

        
        Set<String> zeroCostNodes = new HashSet<>();
        for (DAGNode node : graph.nodes) {
            if (node.cost == 0) {
                zeroCostNodes.add(node.uuid);
            }
        }

        int currentTime = 0;       

        if (Parameter.DEBUG) {
            System.out.println("[Init] currentTime = " + currentTime);
        }

        double resourceUsed = 0;      
        PriorityQueue<Event> eventQueue = new PriorityQueue<>(); 

        
        Map<String, Integer> pendingSuccessors = new HashMap<>();
        for (DAGNode node : graph.nodes) {
            pendingSuccessors.put(node.uuid, succList.get(node.uuid).size());
        }

        
        Map<String, List<String>> nodeToPredecessors = new HashMap<>();
        for (DAGNode node : graph.nodes) {
            nodeToPredecessors.put(node.uuid, new ArrayList<>());
        }
        for (DAGEdge edge : graph.edges) {
            nodeToPredecessors.get(edge.to).add(edge.from);
        }

        
        while (!unscheduledNodes.isEmpty()) {

            
            while (!eventQueue.isEmpty() && eventQueue.peek().time <= currentTime) {
                Event e = eventQueue.poll();
                String finishedNodeUuid = e.nodeUuid;
                DAGNode finishedNode = uuidToNode.get(finishedNodeUuid);

                if (e.eventType == EventType.NODE_FINISH) {
                    if (Parameter.DEBUG) {
                        System.out.println("[Event] Node finished: " + finishedNode.name
                                + " at time=" + e.time);
                    }
                    
                    for (DAGEdge edge : succList.get(finishedNodeUuid)) {
                        String succUuid = edge.to;
                        currentInDegree.put(succUuid, currentInDegree.get(succUuid) - 1);
                        if (Parameter.DEBUG) {
                            System.out.println("    Decrease inDegree of " + succUuid
                                    + " => " + currentInDegree.get(succUuid));
                        }
                    }
                    
                    for (String predUuid : nodeToPredecessors.get(finishedNodeUuid)) {
                        int remain = pendingSuccessors.get(predUuid) - 1;
                        pendingSuccessors.put(predUuid, remain);
                        if (remain == 0) {
                            DAGNode predNode = uuidToNode.get(predUuid);
                            resourceUsed -= predNode.demand;
                            if (Parameter.DEBUG) {
                                System.out.println("    All successors of " + predNode.name
                                        + " done => release resource. used=" + resourceUsed);
                            }
                        }
                    }
                }
            }

            
            List<String> zeroCostNow = new ArrayList<>();
            for (String uuid : unscheduledNodes) {
                if (zeroCostNodes.contains(uuid) && currentInDegree.get(uuid) == 0) {
                    zeroCostNow.add(uuid);
                }
            }
            for (String uuid : zeroCostNow) {
                DAGNode node = uuidToNode.get(uuid);
                int earliestStart = computeEarliestStartTime(uuid, predList, finishTime, uuidToNode, availableTime);
                startTime.put(uuid, earliestStart);
                finishTime.put(uuid, earliestStart); 
                
                for (DAGEdge edge : succList.get(uuid)) {
                    String succ = edge.to;
                    currentInDegree.put(succ, currentInDegree.get(succ) - 1);
                    if (Parameter.DEBUG) {
                        System.out.println("[ZeroCost] Decrease inDegree of " + succ
                                + " => " + currentInDegree.get(succ));
                    }
                }
                
                for (String predUuid : nodeToPredecessors.get(uuid)) {
                    int remain = pendingSuccessors.get(predUuid) - 1;
                    pendingSuccessors.put(predUuid, remain);
                    if (remain == 0) {
                        DAGNode predNode = uuidToNode.get(predUuid);
                        resourceUsed -= predNode.demand;
                        if (Parameter.DEBUG) {
                            System.out.println("    Zero-cost node triggers release from "
                                    + predNode.name + ", resourceUsed=" + resourceUsed);
                        }
                    }
                }
                if (Parameter.DEBUG) {
                    System.out.println("[ZeroCost Scheduling] Node " + node.name
                            + " => start=finish=" + earliestStart);
                }
                unscheduledNodes.remove(uuid);
            }
            if (unscheduledNodes.isEmpty()) {
                break; 
            }

            
            List<String> readyNodes = new ArrayList<>();
            for (String uuid : unscheduledNodes) {
                if (currentInDegree.get(uuid) == 0) {
                    readyNodes.add(uuid);
                }
            }

            
            if (readyNodes.isEmpty()) {
                
                if (!eventQueue.isEmpty()) {
                    int nextEventTime = eventQueue.peek().time;
                    if (Parameter.DEBUG) {
                        System.out.println("[No ready node] Jump time from " + currentTime
                                + " => " + nextEventTime);
                    }
                    currentTime = nextEventTime;  
                    continue; 
                } else {
                    
                    throw new RuntimeException(
                            "Graph has a cycle or is unschedulable. " +
                                    "No ready nodes & no future events, but there are still "
                                    + unscheduledNodes.size() + " unscheduled nodes!");
                }
            }

            
            Map<String, Integer> earliestStartTimes = new HashMap<>();
            Map<String, Integer> earliestFinishTimes = new HashMap<>();
            for (String uuid : readyNodes) {
                DAGNode node = uuidToNode.get(uuid);
                int estWithResource = computeEarliestStartTime(uuid, predList, finishTime, uuidToNode, availableTime);
                earliestStartTimes.put(uuid, estWithResource);
                earliestFinishTimes.put(uuid, estWithResource + node.cost);
            }

            
            Map<String, Double> priorities = new HashMap<>();
            for (String uuid : readyNodes) {
                DAGNode node = uuidToNode.get(uuid);
                double rank = upwardRanks.get(uuid);  
                int priorityEFT = earliestFinishTimes.get(uuid);

                double priority;
                if (Parameter.priorityType == 0) {
                    
                    priority = rank - priorityEFT;
                } else if (Parameter.priorityType == 1) {
                    
                    priority = rank;
                } else {
                    
                    priority = -priorityEFT;
                }
                priorities.put(uuid, alpha * priority + beta * node.demand);

                if (Parameter.DEBUG) {
                    System.out.println("[ReadyNode] " + node.name
                            + ": rank=" + rank
                            + ", earliestStart=" + earliestStartTimes.get(uuid)
                            + ", earliestFinish=" + earliestFinishTimes.get(uuid)
                            + ", priority=" + priority);
                }
            }

            
            List<String> sortedReadyNodes = readyNodes.stream()
                    .sorted((a, b) -> Double.compare(priorities.get(b), priorities.get(a)))
                    .collect(Collectors.toList());

            
            int scheduledCount = 0;
            for (String nodeUuid : sortedReadyNodes) {
                DAGNode node = uuidToNode.get(nodeUuid);

                int estWithResource = computeEarliestStartTime(nodeUuid, predList, finishTime, uuidToNode, availableTime);
                int scheduleTime = Math.max(currentTime, estWithResource);

                
                if (resourceUsed + node.demand <= capacity) {
                    
                    startTime.put(nodeUuid, scheduleTime);
                    finishTime.put(nodeUuid, scheduleTime + node.cost);
                    resourceUsed += node.demand;

                    if (Parameter.DEBUG) {
                        System.out.println("[SchedulingParallel] " + node.name
                                + "(type=" + node.typename + ") => start=" + scheduleTime
                                + ", finish=" + (scheduleTime + node.cost)
                                + ", used=" + resourceUsed
                                + " (demand=" + node.demand + ")");
                    }

                    
                    if (node.cost > 0) {
                        availableTime.put(node.typename, scheduleTime + node.cost);
                    }

                    
                    eventQueue.add(new Event(scheduleTime + node.cost, nodeUuid, EventType.NODE_FINISH));

                    unscheduledNodes.remove(nodeUuid);
                    scheduledCount++;
                    break;
                }
            }

            
            if (scheduledCount == 0) {
                if (!eventQueue.isEmpty()) {
                    int nextEventTime = eventQueue.peek().time;
                    if (Parameter.DEBUG) {
                        System.out.println("[No node scheduled] Jump time from "
                                + currentTime + " => " + nextEventTime);
                    }
                    currentTime = nextEventTime;  
                } else {
                    
                    throw new RuntimeException(
                            "Cannot schedule any node due to resource constraints, and no further events!");
                }
            }
        }

        
        List<ScheduleResult> scheduleResults = new ArrayList<>();
        for (String uuid : uuidToNode.keySet()) {
            DAGNode node = uuidToNode.get(uuid);
            int sTime = startTime.getOrDefault(uuid, 0);
            int fTime = finishTime.getOrDefault(uuid, sTime);
            scheduleResults.add(new ScheduleResult(uuid, node.name, node.typename, sTime, fTime));
        }
        scheduleResults.sort(Comparator.comparingInt(r -> r.startTime));
        return scheduleResults;
    }

    
    private static Map<String, Integer> computeEST(DAGGraph graph, Map<String, DAGNode> uuidToNode) {
        Map<String, Integer> inDeg = new HashMap<>();
        for (DAGNode node : graph.nodes) {
            inDeg.put(node.uuid, 0);
        }
        for (DAGEdge e : graph.edges) {
            inDeg.put(e.to, inDeg.get(e.to) + 1);
        }

        Queue<String> queue = new LinkedList<>();
        for (String uuid : inDeg.keySet()) {
            if (inDeg.get(uuid) == 0) {
                queue.add(uuid);
            }
        }

        List<String> topoOrder = new ArrayList<>();
        while (!queue.isEmpty()) {
            String u = queue.poll();
            topoOrder.add(u);
            for (DAGEdge edge : graph.edges) {
                if (edge.from.equals(u)) {
                    String v = edge.to;
                    inDeg.put(v, inDeg.get(v) - 1);
                    if (inDeg.get(v) == 0) {
                        queue.add(v);
                    }
                }
            }
        }

        Map<String, Integer> est = new HashMap<>();
        for (DAGNode node : graph.nodes) {
            est.put(node.uuid, 0);
        }

        for (String u : topoOrder) {
            DAGNode uNode = uuidToNode.get(u);
            int uEft = est.get(u) + uNode.cost;
            for (DAGEdge edge : graph.edges) {
                if (edge.from.equals(u)) {
                    String v = edge.to;
                    int arrivalTime = uEft + edge.cost;
                    if (arrivalTime > est.get(v)) {
                        est.put(v, arrivalTime);
                    }
                }
            }
        }

        return est;
    }

    
    private static double computeUpwardRankForNode(String nodeId,
                                                   DAGGraph graph,
                                                   Map<String, List<DAGEdge>> succList,
                                                   Map<String, Double> upwardRanks) {
        if (upwardRanks.containsKey(nodeId)) {
            return upwardRanks.get(nodeId);
        }
        DAGNode node = null;
        for (DAGNode n : graph.nodes) {
            if (n.uuid.equals(nodeId)) {
                node = n;
                break;
            }
        }
        if (node == null) {
            throw new RuntimeException("Node not found: " + nodeId);
        }

        double maxSuccRank = 0;
        for (DAGEdge edge : succList.get(nodeId)) {
            String succId = edge.to;
            double succRank = computeUpwardRankForNode(succId, graph, succList, upwardRanks);
            double rank = edge.cost + succRank;
            if (rank > maxSuccRank) {
                maxSuccRank = rank;
            }
        }
        double nodeRank = node.cost + maxSuccRank;
        upwardRanks.put(nodeId, nodeRank);
        return nodeRank;
    }

    
    private static Map<String, Double> computeUpwardRanks(DAGGraph graph) {
        Map<String, Double> upwardRanks = new HashMap<>();
        Map<String, List<DAGEdge>> succList = new HashMap<>();
        for (DAGNode node : graph.nodes) {
            succList.put(node.uuid, new ArrayList<>());
        }
        for (DAGEdge edge : graph.edges) {
            succList.get(edge.from).add(edge);
        }
        for (DAGNode node : graph.nodes) {
            computeUpwardRankForNode(node.uuid, graph, succList, upwardRanks);
        }
        return upwardRanks;
    }

    
    private static int computeEarliestStartTime(String uuid,
                                                Map<String, List<DAGEdge>> predList,
                                                Map<String, Integer> finishTime,
                                                Map<String, DAGNode> uuidToNode,
                                                Map<String, Integer> availableTime) {
        DAGNode node = uuidToNode.get(uuid);
        String type = node.typename;

        int earliestStart = 0;
        for (DAGEdge edge : predList.get(uuid)) {
            String predUuid = edge.from;
            int arrivalTime = finishTime.getOrDefault(predUuid, 0) + edge.cost;
            if (arrivalTime > earliestStart) {
                earliestStart = arrivalTime;
            }
        }
        
        int resourceAvailable = availableTime.getOrDefault(type, 0);
        
        if (node.cost == 0) {
            return earliestStart;
        } else {
            return Math.max(earliestStart, resourceAvailable);
        }
    }
}
