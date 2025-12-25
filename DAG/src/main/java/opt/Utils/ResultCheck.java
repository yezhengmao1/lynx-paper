package opt.Utils;

import opt.Common.ScheduleResult;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ResultCheck {

    
    public static void check(List<ScheduleResult> scheduleResults) {
        
        Map<Integer, Map<String, Integer>> scheduleMap = new HashMap<>();

        for (ScheduleResult result : scheduleResults) {
            
            if (result.finishTime > result.startTime) {
                
                for (int time = result.startTime; time < result.finishTime; time++) {
                    
                    scheduleMap.putIfAbsent(time, new HashMap<>());
                    Map<String, Integer> typeCountMap = scheduleMap.get(time);

                    
                    if (typeCountMap.containsKey(result.typename)) {
                        int count = typeCountMap.get(result.typename);
                        if (count > 0) {
                            
                            throw new RuntimeException("资源类型 " + result.typename + " 在时间 " + time + " 上有冲突，多个任务同时执行！");
                        }
                    }

                    
                    typeCountMap.put(result.typename, typeCountMap.getOrDefault(result.typename, 0) + 1);
                }
            }
        }

        System.out.println("调度结果检查通过，没有资源冲突");
    }
}
