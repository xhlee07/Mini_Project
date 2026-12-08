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
let recoveryCalls=0;
let signupCalls=0;
let resendSignupCalls=0;
const mailResults:Record<string,string>[]=[];
let failPdf=false;
globalThis.fetch=async (input:RequestInfo|URL,init?:RequestInit)=>{
 const url=String(input);const headers=new Headers(init?.headers);
 if(url.endsWith('/ctfly_session_profile')){const session=headers.get('X-CTFLY-Session');return Response.json(session&&session!=='expired'?{id:'00000000-0000-4000-8000-000000000001'}:{message:'Sign in required'},{status:session&&session!=='expired'?200:401});}
 if(url.endsWith('/ctfly_snapshot'))return Response.json({profile:{role:headers.get('X-CTFLY-Session')==='customer'?'customer':'staff',active:true}});
 if(url.includes('/storage/v1/object/')){if(headers.get('apikey')!=='sb_secret_fixture'||headers.has('Authorization'))throw Error('Storage service key handling incorrect');uploaded=true;return Response.json({});}
 if(url.endsWith('/ctfly_issue_recovery')){const b=JSON.parse(String(init?.body));if(headers.get('apikey')!=='sb_secret_fixture')return Response.json({message:'Not allowed'},{status:401});recoveryCalls++;return Response.json(b.p_email==='member@example.com'?{status:'issued',code:'654321'}:{status:'absent'});}
 if(url.endsWith('/rpc/ctfly_signup')){const b=JSON.parse(String(init?.body));if(headers.get('apikey')!=='sb_secret_fixture')return Response.json({message:'Not allowed'},{status:401});if(b.p_email==='taken@example.com')return Response.json({message:'An account with this email already exists.'},{status:400});return Response.json({message:'Check your email for your verification code.'});}
 if(url.endsWith('/ctfly_issue_signup')){const b=JSON.parse(String(init?.body));if(headers.get('apikey')!=='sb_secret_fixture')return Response.json({message:'Not allowed'},{status:401});signupCalls++;if(b.p_email==='taken@example.com')return Response.json({message:'An account with this email already exists.'},{status:400});return Response.json({status:'issued',code:'123456'});}
 if(url.endsWith('/ctfly_issue_signup_resend')){const b=JSON.parse(String(init?.body));if(headers.get('apikey')!=='sb_secret_fixture')return Response.json({message:'Not allowed'},{status:401});resendSignupCalls++;return Response.json(b.p_email==='new@example.com'?{status:'issued',code:'234567'}:{status:'absent'});}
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
const product=await call({operation:'product',base64:'/9j/AA=='},{'X-CTFLY-Session':'staff'});
const productData=await product.json();check(product.status===200&&productData.url.startsWith('https://fixture.supabase.test/storage/v1/object/public/product-images/00000000-0000-4000-8000-000000000001/'),'Product photo belongs to staff folder');
const invalidRecovery=await call({operation:'recovery',email:'not-an-email'});
check(invalidRecovery.status===400,'Recovery rejects an invalid email');
const unconfigured=await call({operation:'recovery',email:'member@example.com'});
const unconfiguredBody=await unconfigured.json();
check(unconfigured.status===503&&unconfiguredBody.message==='Email delivery is not configured.'&&!JSON.stringify(unconfiguredBody).includes('654321')&&recoveryCalls===0,'Recovery does not reveal a code when mail is not configured');
const weakSignup=await call({operation:'signup',email:'new@example.com',password:'Password123',name:'New Player',dob:'2000-01-01',phone:'0123456789'});
check(weakSignup.status===400&&(await weakSignup.json()).message==='Password must be at least 8 characters and include uppercase, lowercase, and a special character.'&&signupCalls===0,'Signup rejects a password without a special character');
const blankPhone=await call({operation:'signup',email:'new@example.com',password:'Password1!',name:'New Player',dob:'2000-01-01',phone:' '});
check(blankPhone.status===400&&(await blankPhone.json()).message==='Enter your phone number.'&&signupCalls===0,'Signup requires a phone number');
const shortPhone=await call({operation:'signup',email:'new@example.com',password:'Password1!',name:'New Player',dob:'2000-01-01',phone:'012345678'});
check(shortPhone.status===400&&(await shortPhone.json()).message==='Enter a phone number of 10 or 11 digits.'&&signupCalls===0,'Signup rejects a phone number outside 10 to 11 digits');
const unconfiguredSignup=await call({operation:'signup',email:'new@example.com',password:'Password1!',name:'New Player',dob:'2000-01-01',phone:'0123456789'});
const unconfiguredSignupBody=await unconfiguredSignup.json();
check(unconfiguredSignup.status===503&&unconfiguredSignupBody.message==='Email delivery is not configured.'&&signupCalls===0,'Signup fails fast when mail is not configured');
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
const takenSignup=await call({operation:'signup',email:'taken@example.com',password:'Password1!',name:'New Player',dob:'2000-01-01',phone:'0123456789'});
check(takenSignup.status===400&&(await takenSignup.json()).message==='An account with this email already exists.'&&!sentMail,'Duplicate signup returns validation error without emailing');
const newSignup=await call({operation:'signup',email:'New@Example.com',password:'Password1!',name:'New Player',dob:'2000-01-01',phone:'0123456789'});
const newSignupBody=await newSignup.json();
check(newSignup.status===200&&!('access_token' in newSignupBody)&&!JSON.stringify(newSignupBody).includes('123456')&&newSignupBody.message==='Check your email for your verification code.','Signup requires verification and hides the code');
check(sentMail?.to?.[0]==='new@example.com'&&sentMail?.subject==='CTFLY · Confirm your email'&&String(sentMail?.text).includes('123456')&&String(sentMail?.html).includes('CTFLY · Join the club')&&String(sentMail?.html).includes('123456'),'Signup verification email uses CTFLY template with 6-digit code');
sentMail=undefined;
const resentSignup=await call({operation:'resend_signup',email:'New@Example.com'});
const resentSignupBody=await resentSignup.json();
check(resentSignup.status===200&&!JSON.stringify(resentSignupBody).includes('234567')&&sentMail?.to?.[0]==='new@example.com'&&String(sentMail?.html).includes('234567')&&resendSignupCalls===1,'Resend signup emails a fresh verification code');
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
console.log('PASS: Edge contracts including recipient ownership, full branded receipt, inline logo, PDF attachment, retryable PDF failure, and recovery email. No external network or email.');
