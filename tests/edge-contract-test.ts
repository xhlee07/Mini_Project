// Auth/storage/mail worker contract tests with an in-process fake backend. No external network or email.
let handler:(req:Request)=>Promise<Response>;
const originalServe=Deno.serve;
Deno.serve=((f:(req:Request)=>Promise<Response>)=>{handler=f;return {} as Deno.HttpServer}) as typeof Deno.serve;
for(const key of ['SMTP_USER','SMTP_APP_PASSWORD','RESEND_API_KEY','RECEIPT_FROM'])Deno.env.delete(key);
Deno.env.set('SUPABASE_URL','https://fixture.supabase.test');
Deno.env.set('SUPABASE_SECRET_KEYS',JSON.stringify({default:'sb_secret_fixture'}));
Deno.env.set('SUPABASE_PUBLISHABLE_KEYS',JSON.stringify({default:'sb_publishable_fixture'}));
let uploaded=false;let recipientArgument=false;
let mailConfigured=false;let sentMail:Record<string,any>|undefined;
let recoveryCalls=0;let signupCalls=0;
const mailResults:Record<string,string>[]=[];
let failPdf=false;
globalThis.fetch=async (input:RequestInfo|URL,init?:RequestInit)=>{
 const url=String(input);const headers=new Headers(init?.headers);
 if(url.endsWith('/ctfly_session_profile')){const session=headers.get('X-CTFLY-Session');return Response.json(session&&session!=='expired'?{id:'00000000-0000-4000-8000-000000000001'}:{message:'Sign in required'},{status:session&&session!=='expired'?200:401});}
 if(url.endsWith('/ctfly_snapshot'))return Response.json({profile:{role:headers.get('X-CTFLY-Session')==='customer'?'customer':'staff',active:true}});
 if(url.includes('/storage/v1/object/')){if(headers.get('apikey')!=='sb_secret_fixture'||headers.has('Authorization'))throw Error('Storage service key handling incorrect');uploaded=true;return Response.json({});}
 if(url.endsWith('/ctfly_issue_recovery')){const b=JSON.parse(String(init?.body));if(headers.get('apikey')!=='sb_secret_fixture')return Response.json({message:'Not allowed'},{status:401});recoveryCalls++;return Response.json(b.p_email==='member@example.com'?{status:'issued',code:'654321'}:{status:'absent'});}
 if(url.endsWith('/ctfly_issue_signup')){const b=JSON.parse(String(init?.body));if(headers.get('apikey')!=='sb_secret_fixture')return Response.json({message:'Not allowed'},{status:401});signupCalls++;return Response.json(b.p_email==='new@example.com'?{status:'issued',code:'112233'}:{status:'absent'});}
 if(url.endsWith('/ctfly_receipt_worker')){const b=JSON.parse(String(init?.body));if(b.p_secret!=='private-fixture-secret')return Response.json({message:'Worker authentication failed'},{status:400});recipientArgument=Boolean(b.p_data.email);if(b.p_operation==='claim')return Response.json([{email:'member@example.com',bill:{id:'fixture-bill-1',kind:'Booking',created_at:'2026-10-14T02:00:00Z',status:'Paid',environment:'test',method:'Test TNG',subtotal:1200,discount:0,total:1200,points:12,details:{activity:'PC',duration_minutes:120,customer_name:failPdf?'Άννα':'Customer'}}}]);if(b.p_operation==='result')mailResults.push(b.p_data);return Response.json({configured:mailConfigured});}
 if(url.startsWith('https://raw.githubusercontent.com/')&&failPdf)return new Response('Font unavailable',{status:503});
 if(url==='https://api.resend.com/emails'){sentMail=JSON.parse(String(init?.body));return Response.json({id:'mock-mail-id'});}
 throw Error('Unexpected outbound request');
};
await import('../supabase/functions/club-services/index.ts');
const call=(body:unknown,headers:Record<string,string>={})=>handler(new Request('https://fixture/functions',{method:'POST',headers:{'Content-Type':'application/json',...headers},body:JSON.stringify(body)}));
function check(value:boolean,label:string){if(!value)throw Error(label);}
check((await call({operation:'poster'})).status===401,'Unsigned request denied');
check((await call({operation:'poster'},{'X-CTFLY-Session':'expired'})).status===401,'Expired login denied');
check((await call({operation:'poster',base64:'/9j/AA=='},{'X-CTFLY-Session':'customer'})).status===403,'Customer upload denied');
check((await call({operation:'poster',base64:'bm90anBlZw=='},{'X-CTFLY-Session':'staff'})).status===400,'Non JPEG denied');
const poster=await call({operation:'poster',base64:'/9j/AA=='},{'X-CTFLY-Session':'staff'});check(poster.status===200&&uploaded,'Staff upload accepted');
const posterData=await poster.json();check(posterData.url.startsWith('https://fixture.supabase.test/storage/v1/object/public/event-posters/00000000-0000-4000-8000-000000000001/'),'Poster belongs to staff folder');
const invalidRecovery=await call({operation:'recovery',email:'not-an-email'});
check(invalidRecovery.status===400,'Recovery rejects an invalid email');
const unconfigured=await call({operation:'recovery',email:'member@example.com'});
const unconfiguredBody=await unconfigured.json();
check(unconfigured.status===503&&unconfiguredBody.message==='Email delivery is not configured.'&&!JSON.stringify(unconfiguredBody).includes('654321')&&recoveryCalls===0,'Recovery does not reveal a code when mail is not configured');
const unconfiguredSignup=await call({operation:'verification',email:'new@example.com'});
const unconfiguredSignupBody=await unconfiguredSignup.json();
check(unconfiguredSignup.status===503&&unconfiguredSignupBody.message==='Email delivery is not configured.'&&!JSON.stringify(unconfiguredSignupBody).includes('112233')&&signupCalls===0,'Signup verification does not reveal a code when mail is not configured');
check((await call({operation:'dispatch'},{'X-Receipt-Worker':'wrong'})).status===403,'Wrong worker secret denied');
const mail=await call({operation:'dispatch',email:'somebody@example.com'},{'X-Receipt-Worker':'private-fixture-secret'});const state=await mail.json();check(mail.status===200&&state.configured===false&&state.processed===0&&!recipientArgument,'No mail before configuration and no caller-supplied recipient');
mailConfigured=true;Deno.env.set('RESEND_API_KEY','mock-only');Deno.env.set('RECEIPT_FROM','CTFLY <cafe@example.com>');
sentMail=undefined;
const absent=await call({operation:'recovery',email:'nobody@example.com'});
const absentBody=await absent.json();
check(absent.status===200&&!('code' in absentBody)&&!sentMail&&absentBody.message==='If an account exists, a recovery code has been sent to that email.','Unknown account gets the same notice and no email');
const sent=await call({operation:'recovery',email:'Member@Example.com'});
const sentBody=await sent.json();
check(sent.status===200&&sentBody.message==='If an account exists, a recovery code has been sent to that email.'&&!JSON.stringify(sentBody).includes('654321'),'Recovery response hides the code');
check(sentMail?.to?.[0]==='member@example.com'&&sentMail?.subject==='Your CTFLY recovery code'&&String(sentMail?.text).includes('654321')&&!sentMail?.html.includes('cid:ctfly-logo'),'Recovery code is emailed to the registered address');
sentMail=undefined;
const invalidSignup=await call({operation:'verification',email:'not-an-email'});
check(invalidSignup.status===400,'Signup verification rejects an invalid email');
const absentSignup=await call({operation:'verification',email:'member@example.com'});
const absentSignupBody=await absentSignup.json();
check(absentSignup.status===200&&!('code' in absentSignupBody)&&!sentMail&&absentSignupBody.message==='If this address is waiting for verification, a code has been sent.','Confirmed or unknown address gets the same notice and no email');
const sentSignup=await call({operation:'verification',email:'New@Example.com'});
const sentSignupBody=await sentSignup.json();
check(sentSignup.status===200&&sentSignupBody.message==='If this address is waiting for verification, a code has been sent.'&&!JSON.stringify(sentSignupBody).includes('112233'),'Signup verification response hides the code');
check(sentMail?.to?.[0]==='new@example.com'&&sentMail?.subject==='Your CTFLY verification code'&&String(sentMail?.text).includes('112233'),'Signup verification code is emailed to the new address');
sentMail=undefined;
const delivered=await call({operation:'dispatch',email:'attacker@example.com'},{'X-Receipt-Worker':'private-fixture-secret'});
check((await delivered.json()).processed===1&&mailResults.at(-1)?.status==='Sent','Configured worker records successful delivery');
check(sentMail?.to[0]==='member@example.com'&&!recipientArgument,'Receipt recipient comes from the server-owned job');
check(sentMail?.html.includes('cid:ctfly-logo')&&sentMail?.html.includes('0173707898')&&sentMail?.html.includes('120 minutes'),'Complete branded email body');
check(sentMail?.attachments.length===2&&sentMail?.attachments[0].content_id==='ctfly-logo'&&sentMail?.attachments[0].content_type==='image/jpeg','Inline logo is attached with matching Content-ID');
check(atob(sentMail?.attachments[1].content??'').startsWith('%PDF-'),'Email includes a valid PDF attachment');
sentMail=undefined;mailResults.length=0;failPdf=true;
const failedPdf=await call({operation:'dispatch'},{'X-Receipt-Worker':'private-fixture-secret'});
check((await failedPdf.json()).processed===0&&mailResults.at(-1)?.status==='Failed'&&!sentMail,'PDF generation failure remains retryable and never sends a receipt without its PDF');
Deno.serve=originalServe;
console.log('PASS: Edge contracts including recipient ownership, full branded receipt, inline logo, PDF attachment, retryable PDF failure, recovery email, and signup verification email. No external network or email.');
