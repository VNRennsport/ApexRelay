package dev.apexrelay;

public class GravityOrder {
  public static void main(String[] args){
    for(int lag:new int[]{0,1,2,5,9}){
      GravityFilter g=new GravityFilter();
      int accepted=0;
      for(int i=0;i<100;i++){
        long now=(1000L+10*i)*1000000L;
        g.gyro(0,0,0,now);
        if(g.accel(9.81f,0,0,now-lag*1000000L))accepted++;
      }
      System.out.printf("gyro first, accel age %d ms, accepted %d/100%n",lag,accepted);
    }
  }
}
