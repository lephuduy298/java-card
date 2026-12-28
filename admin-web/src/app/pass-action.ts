export interface PassPeriod {scope:number;start:string;end:string;}

export function passActionLabel(scope:number,periods:PassPeriod[],day:string):string {
  if(periods.some(p=>p.scope===scope&&p.end>=day))return 'Gia hạn';
  return periods.some(p=>(p.scope&scope)!==0&&p.end>=day)?'Đăng ký kỳ tiếp theo':'Đăng ký';
}
