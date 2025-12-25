package opt.Utils;

import opt.Common.DAGEdge;
import opt.Common.DAGGraph;
import opt.Common.DAGNode;

import java.util.*;

public class DAGLongestPathFinder {

    public static Set<DAGNode> findLongestPath(DAGGraph graph) {
        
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

        
        List<String> topoOrder = new ArrayList<>();
        Queue<String> queue = new LinkedList<>();

        
        for (String uuid : inDegree.keySet()) {
            if (inDegree.get(uuid) == 0) {
                queue.offer(uuid);
            }
        }

        while (!queue.isEmpty()) {
            String u = queue.poll();
            topoOrder.add(u);

            for (DAGEdge edge : succList.get(u)) {
                String v = edge.to;
                inDegree.put(v, inDegree.get(v) - 1);
                if (inDegree.get(v) == 0) {
                    queue.offer(v);
                }
            }
        }

        if (topoOrder.size() != graph.nodes.size()) {
            throw new RuntimeException("Graph has a cycle!");
        }

        
        Map<String, Integer> distance = new HashMap<>();
        Map<String, String> predecessor = new HashMap<>();

        
        for (String uuid : uuidToNode.keySet()) {
            distance.put(uuid, Integer.MIN_VALUE);
            predecessor.put(uuid, null);
        }

        
        for (String uuid : uuidToNode.keySet()) {
            if (predList.get(uuid).isEmpty()) {
                distance.put(uuid, 0);
            }
        }

        
        for (String u : topoOrder) {
            for (DAGEdge edge : succList.get(u)) {
                String v = edge.to;
                int weight = uuidToNode.get(v).cost + edge.cost; 
                if (distance.get(u) + weight > distance.get(v)) {
                    distance.put(v, distance.get(u) + weight);
                    predecessor.put(v, u);
                }
            }
        }

        
        String maxNode = null;
        int maxDistance = Integer.MIN_VALUE;
        for (String uuid : uuidToNode.keySet()) {
            
            if (succList.get(uuid).isEmpty()) {
                if (distance.get(uuid) > maxDistance) {
                    maxDistance = distance.get(uuid);
                    maxNode = uuid;
                }
            }
        }

        if (maxNode == null) {
            throw new RuntimeException("No ending node found!");
        }

        
        Set<DAGNode> longestPath = new HashSet<>();
        String current = maxNode;
        while (current != null) {
            longestPath.add(uuidToNode.get(current));
            current = predecessor.get(current);
        }

        


        return longestPath;
    }

    
    public static void main(String[] args) {
        String path = "demo"; 
        DAGGraph graph = DAGGraphReader.readGraphFromJSON("data/" + path + ".json");

        Set<DAGNode> longestPath = findLongestPath(graph);

        
        System.out.println("Longest Path:");
        for (DAGNode node : longestPath) {
            System.out.println("Node UUID: " + node.uuid + ", Name: " + node.name + ", Type: " + node.typename);
        }

        
        int totalCost = 0;
        for (DAGNode node : longestPath) {
            totalCost += node.cost;
        }

        System.out.println("\nTotal Cost (Execution Time) of Longest Path: " + totalCost);
    }
}
